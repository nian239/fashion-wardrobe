/* ============================================================
   API 客户端：统一同源请求、错误映射、5xx 自动重试、离线提示
   - 4xx 不重试（参数/权限/状态冲突，重试无意义）
   - 5xx 指数退避重试，最多 3 次
   - 网络中断直接提示离线，不抛裸异常给页面
   - 写操作自动带 Idempotency-Key（同一业务动作重试不重复提交）
   - 支持外部 AbortSignal：页面级并发请求可主动取消
   ============================================================ */
(function (global) {
  const BASE = '';
  const ERR_TEXT = {
    40000: '参数不正确，请检查后重试',
    40100: '请先登录',
    40300: '当前账号没有权限执行该操作',
    40400: '内容不存在或已下架',
    40900: '操作冲突，请刷新后重试',
    42900: '操作过于频繁，请稍后再试',
    50000: '服务暂时不可用，请稍后再试'
  };

  class ApiError extends Error {
    constructor(code, message, status) {
      super(message || ERR_TEXT[code] || '请求失败');
      this.code = code;
      this.status = status;
      this.aborted = false;
    }
  }

  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

  /** 幂等键：优先 crypto.randomUUID，降级为时间戳+随机串（jsdom/旧浏览器无 crypto 时也可用） */
  function newIdempotencyKey() {
    try {
      if (global.crypto && typeof global.crypto.randomUUID === 'function') {
        return global.crypto.randomUUID();
      }
    } catch (e) { /* 忽略：降级 */ }
    return 'k-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 12);
  }

  /** 拼查询串：自动剔除 null / undefined / 空串 */
  function qs(params) {
    const search = new URLSearchParams();
    Object.keys(params || {}).forEach((k) => {
      const v = params[k];
      if (v === null || v === undefined || v === '') return;
      search.set(k, v);
    });
    const text = search.toString();
    return text ? '?' + text : '';
  }

  async function request(path, options = {}) {
    const {
      method = 'GET', body, retry = true, timeout = 15000,
      signal, idempotencyKey, headers: extraHeaders, form
    } = options;
    const retries = retry ? 3 : 0;
    const mutating = method !== 'GET' && method !== 'HEAD' && method !== 'OPTIONS';
    // 幂等键：同一次调用（含内部 5xx 重试）复用同一 key；
    // 页面若要让"用户再次点击提交"也视为同一业务动作，显式传 idempotencyKey 复用即可。
    const idemKey = idempotencyKey !== undefined && idempotencyKey !== null
      ? String(idempotencyKey)
      : (mutating ? newIdempotencyKey() : null);
    let lastErr;

    for (let attempt = 0; attempt <= retries; attempt++) {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), timeout);
      let externallyAborted = false;
      if (signal) {
        if (signal.aborted) {
          externallyAborted = true;
          controller.abort();
        } else if (typeof signal.addEventListener === 'function') {
          signal.addEventListener('abort', () => { externallyAborted = true; controller.abort(); }, { once: true });
        }
      }
      try {
        const headers = {};
        if (body) headers['Content-Type'] = 'application/json';
        if (idemKey) headers['Idempotency-Key'] = idemKey;
        if (extraHeaders) Object.keys(extraHeaders).forEach((k) => { headers[k] = extraHeaders[k]; });

        let payload;
        if (form) {
          payload = form; // FormData：浏览器自行设置 multipart 边界，禁止手动设 Content-Type
        } else if (body) {
          payload = JSON.stringify(body);
        }

        const res = await fetch(BASE + path, {
          method,
          credentials: 'same-origin',
          headers,
          body: payload,
          signal: controller.signal
        });
        clearTimeout(timer);

        const text = await res.text();
        let json = null;
        try { json = text ? JSON.parse(text) : null; } catch (e) { /* 非 JSON 响应 */ }

        if (res.ok && json && json.code === 0) {
          return json.data;
        }
        const code = json ? json.code : res.status * 100;
        const message = (json && json.message) || ERR_TEXT[code] || `请求失败（${res.status}）`;

        // 4xx 不重试
        if (res.status >= 400 && res.status < 500) {
          throw new ApiError(code, message, res.status);
        }
        lastErr = new ApiError(code, message, res.status);
      } catch (err) {
        clearTimeout(timer);
        if (err instanceof ApiError) throw err;
        if (externallyAborted) {
          const aborted = new ApiError(0, '请求已取消', 0);
          aborted.aborted = true;
          throw aborted;
        }
        // 网络错误/超时：退避后重试
        lastErr = new ApiError(0, navigator.onLine === false ? '当前处于离线状态' : '网络异常，请检查连接', 0);
      }
      if (attempt < retries) await sleep(400 * Math.pow(2, attempt));
    }
    throw lastErr || new ApiError(0, '请求失败', 0);
  }

  const api = {
    get: (p, opt) => request(p, { ...opt, method: 'GET' }),
    post: (p, body, opt) => request(p, { ...opt, method: 'POST', body }),
    put: (p, body, opt) => request(p, { ...opt, method: 'PUT', body }),
    del: (p, opt) => request(p, { ...opt, method: 'DELETE' }),

    /* ---- 幂等与取消 ---- */
    /** 生成幂等键：同一业务动作（含用户重试）复用同一个 key 即可由服务端去重 */
    idempotencyKey: () => newIdempotencyKey(),
    /** 页面级取消器：把 signal 传给 api.get/post 等，取消在途请求 */
    abortController: () => (typeof AbortController === 'function' ? new AbortController() : null),

    /* ---- 身份 ---- */
    me: () => request('/api/auth/me', { retry: false }),
    login: (username, password) => request('/api/auth/login', { method: 'POST', body: { username, password }, retry: false }),
    register: (payload) => request('/api/auth/register', { method: 'POST', body: payload, retry: false }),
    logout: () => request('/api/auth/logout', { method: 'POST' }),

    /* ---- 商品 ---- */
    products: (params = {}) => request('/api/products' + qs(params)),
    meta: () => request('/api/products/meta'),
    product: (id) => request('/api/products/' + id),
    sizeRecommend: (id) => request('/api/products/' + id + '/size-recommend'),

    /* ---- 商品图册（商家侧） ---- */
    uploadProductImage: (productId, file) => {
      const fd = new FormData();
      fd.append('file', file, file.name || 'image');
      return request('/api/merchant/products/' + productId + '/images', { method: 'POST', form: fd, timeout: 30000 });
    },
    productImages: (productId) => request('/api/merchant/products/' + productId + '/images'),
    deleteProductImage: (productId, imageId) =>
      request('/api/merchant/products/' + productId + '/images/' + imageId, { method: 'DELETE' }),
    setProductCover: (productId, imageId) =>
      request('/api/merchant/products/' + productId + '/images/' + imageId + '/cover', { method: 'POST' }),
    reorderProductImages: (productId, imageIds) =>
      request('/api/merchant/products/' + productId + '/images/order', { method: 'PUT', body: { imageIds } }),

    /* ---- 浏览足迹（P1-3） ---- */
    recordHistory: (productId) => request('/api/history/' + productId, { method: 'POST' }),
    history: () => request('/api/history'),
    deleteHistory: (productId) => request('/api/history/' + productId, { method: 'DELETE' }),
    clearHistory: () => request('/api/history', { method: 'DELETE' }),

    /* ---- 评价晒单 + 身材相似参考 ---- */
    reviews: (params = {}) => request('/api/reviews' + qs(params)),
    reviewSummary: (productId) => request('/api/reviews/summary' + qs({ productId })),
    reviewEligible: (productId) => request('/api/reviews/eligible' + qs({ productId })),
    createReview: (payload) => request('/api/reviews', { method: 'POST', body: payload }),
    appendReview: (id, content) => request('/api/reviews/' + id + '/append', { method: 'POST', body: { content } }),
    helpfulReview: (id) => request('/api/reviews/' + id + '/helpful', { method: 'POST' }),
    replyReview: (id, content) => request('/api/reviews/' + id + '/reply', { method: 'POST', body: { content } }),
    similarSize: (productId) => request('/api/reviews/similar-size' + qs({ productId })),

    /* ---- 衣帽间：场景分组 ---- */
    rooms: () => request('/api/wardrobe/rooms'),
    createRoom: (payload) => request('/api/wardrobe/rooms', { method: 'POST', body: payload }),
    updateRoom: (id, payload) => request('/api/wardrobe/rooms/' + id, { method: 'PUT', body: payload }),
    deleteRoom: (id) => request('/api/wardrobe/rooms/' + id, { method: 'DELETE' }),
    roomItems: (id, category) => request('/api/wardrobe/rooms/' + id + '/items' + qs({ category })),

    /* ---- 衣帽间：我的衣物 ---- */
    items: (params = {}) => request('/api/wardrobe/items' + qs(params)),
    addItem: (payload) => request('/api/wardrobe/items', { method: 'POST', body: payload }),
    updateItem: (id, payload) => request('/api/wardrobe/items/' + id, { method: 'PUT', body: payload }),
    retireItem: (id) => request('/api/wardrobe/items/' + id + '/retire', { method: 'POST' }),
    removeItem: (id) => request('/api/wardrobe/items/' + id, { method: 'DELETE' }),

    /* ---- 衣帽间：我的搭配 ---- */
    outfits: () => request('/api/wardrobe/outfits'),
    saveOutfit: (payload) => request('/api/wardrobe/outfits', { method: 'POST', body: payload }),
    deleteOutfit: (id) => request('/api/wardrobe/outfits/' + id, { method: 'DELETE' }),
    outfitFeedback: (id, feedback) => request('/api/wardrobe/outfits/' + id + '/feedback', { method: 'POST', body: { feedback } }),
    recordWear: (payload) => request('/api/wardrobe/wear', { method: 'POST', body: payload }),
    styleDna: () => request('/api/wardrobe/style-dna'),
    insights: () => request('/api/wardrobe/insights'),
    outfitOfDay: (params = {}) => request('/api/wardrobe/outfit-of-day' + qs(params)),
    wardrobePref: (enabled) => request('/api/wardrobe/pref' + qs({ enabled })),

    /* ---- 设计06：批量导入与批量操作 ---- */
    batchAddItems: (items) => request('/api/wardrobe/items/batch', { method: 'POST', body: { items } }),
    batchMoveItems: (itemIds, roomId) => request('/api/wardrobe/items/batch/move', { method: 'POST', body: { itemIds, roomId } }),
    batchRetireItems: (itemIds) => request('/api/wardrobe/items/batch/retire', { method: 'POST', body: { itemIds } }),
    batchDeleteItems: (itemIds) => request('/api/wardrobe/items/batch', { method: 'DELETE', body: { itemIds } }),

    /* ---- P2-1 AI 造型师（游客可读） ---- */
    stylistSuggest: (productId, limit = 5) => request('/api/stylist/suggest' + qs({ productId, limit })),

    /* ---- AI 尺码与搭配顾问（只读，游客可读；后端 5 秒降级） ---- */
    aiChat: (message) => request('/api/ai/chat', { method: 'POST', body: { message }, retry: false, timeout: 8000 }),

    /* ---- 衣帽间：候选（我的衣物）与缺件补齐（商库） ---- */
    candidates: (params = {}) => request('/api/wardrobe/candidates' + qs(params)),
    fillCandidates: (params = {}) => request('/api/wardrobe/fill-candidates' + qs(params)),

    /* ---- 双收藏 ---- */
    wishlist: () => request('/api/wishlist'),
    addWishlist: (productId) => request('/api/wishlist', { method: 'POST', body: { productId } }),
    removeWishlist: (productId) => request('/api/wishlist/' + productId, { method: 'DELETE' }),
    subscribeAlert: (productId, skuId) => request('/api/wishlist/alert', { method: 'POST', body: { productId, skuId } }),
    offAlert: (productId) => request('/api/wishlist/alert/off', { method: 'POST', body: { productId } }),
    alertState: (productId) => request('/api/wishlist/alert/state/' + productId),

    /* ---- 档案 ---- */
    profile: () => request('/api/auth/me'), // 后端无 GET /user/profile，用户资料统一从 me 取
    saveProfile: (payload) => request('/api/user/profile', { method: 'PUT', body: payload }),
    bodyProfile: () => request('/api/user/body-profile'),
    saveBodyProfile: (payload) => request('/api/user/body-profile', { method: 'PUT', body: payload }),

    /* ---- 收货地址簿（P0-4） ---- */
    addresses: () => request('/api/addresses'),
    defaultAddress: () => request('/api/addresses/default'),
    createAddress: (payload) => request('/api/addresses', { method: 'POST', body: payload }),
    updateAddress: (id, payload) => request('/api/addresses/' + id, { method: 'PUT', body: payload }),
    deleteAddress: (id) => request('/api/addresses/' + id, { method: 'DELETE' }),
    setDefaultAddress: (id) => request('/api/addresses/' + id + '/default', { method: 'PUT' }),

    /* ---- 购物车 / 订单 ---- */
    cart: () => request('/api/cart'),
    addCart: (skuId, quantity = 1) => request('/api/cart', { method: 'POST', body: { skuId, quantity } }),
    updateCart: (id, quantity) => request('/api/cart/' + id, { method: 'PUT', body: { quantity } }),
    removeCart: (id) => request('/api/cart/' + id, { method: 'DELETE' }),
    createOrder: (payload) => request('/api/orders', { method: 'POST', body: payload }),
    orders: (page = 1, size = 20) => request('/api/orders' + qs({ page, size })),
    order: (id) => request('/api/orders/' + id),
    pay: (id) => request('/api/orders/' + id + '/pay', { method: 'POST' }),
    cancelOrder: (id, reason) => request('/api/orders/' + id + '/cancel', { method: 'POST', body: { reason } }),
    confirmOrder: (id) => request('/api/orders/' + id + '/confirm', { method: 'POST' }),

    /* ---- 退款 / 售后（P0-3，买家侧） ---- */
    refunds: () => request('/api/refunds/mine'),
    applyRefund: (payload) => request('/api/refunds', { method: 'POST', body: payload }),
    refundDetail: (id) => request('/api/refunds/' + id),
    returnShip: (id, company, tracking) => request('/api/refunds/' + id + '/return-ship', { method: 'POST', body: { company, tracking } }),

    /* ---- 商家入驻（USER） ---- */
    applyStatus: () => request('/api/merchant/apply'),
    applyMerchant: (payload) => request('/api/merchant/apply', { method: 'POST', body: payload }),

    /* ---- 商家工作台（MERCHANT） ---- */
    merchantOverview: () => request('/api/merchant/overview'),
    merchantShop: () => request('/api/merchant/shop'),
    saveMerchantShop: (payload) => request('/api/merchant/shop', { method: 'PUT', body: payload }),
    merchantProducts: (params = {}) => request('/api/merchant/products' + qs(params)),
    createProduct: (payload) => request('/api/merchant/products', { method: 'POST', body: payload }),
    importProducts: (payload) => request('/api/merchant/products/import', { method: 'POST', body: payload, timeout: 120000 }),
    batchSale: (payload) => request('/api/merchant/products/batch/sale', { method: 'POST', body: payload }),
    batchUpdate: (payload) => request('/api/merchant/products/batch', { method: 'PUT', body: payload }),
    toggleProductSale: (id, onSale) => request('/api/merchant/products/' + id + '/sale' + qs({ onSale }), { method: 'POST' }),
    updateSku: (skuId, payload) => request('/api/merchant/skus/' + skuId, { method: 'PUT', body: payload }),
    productForEdit: (id) => request('/api/merchant/products/' + id + '/edit'),
    updateProduct: (id, payload) => request('/api/merchant/products/' + id, { method: 'PUT', body: payload }),
    addProductSku: (id, payload) => request('/api/merchant/products/' + id + '/skus', { method: 'POST', body: payload }),
    updateSkuFull: (skuId, payload) => request('/api/merchant/skus/' + skuId + '/full', { method: 'PUT', body: payload }),
    updateSizeSpec: (skuId, payload) => request('/api/merchant/skus/' + skuId + '/size-spec', { method: 'PUT', body: payload }),
    toggleSku: (skuId, enabled) => request('/api/merchant/skus/' + skuId + '/enabled' + qs({ enabled }), { method: 'PUT' }),
    deleteSku: (skuId) => request('/api/merchant/skus/' + skuId, { method: 'DELETE' }),
    merchantTrend: (days = 7) => request('/api/merchant/trend' + qs({ days })),
    merchantTopProducts: (days = 7, limit = 5) => request('/api/merchant/top-products' + qs({ days, limit })),
    merchantOrders: (params = {}) => request('/api/merchant/orders' + qs(params)),
    shipOrder: (id, payload) => request('/api/merchant/orders/' + id + '/ship', { method: 'POST', body: payload }),

    /* ---- 退款处理（P0-3，商家侧） ---- */
    merchantRefunds: (params = {}) => request('/api/merchant/refunds' + qs(params)),
    merchantRefundDetail: (id) => request('/api/merchant/refunds/' + id),
    approveRefund: (id, returnAddr) => request('/api/merchant/refunds/' + id + '/approve', { method: 'POST', body: { returnAddr } }),
    rejectRefund: (id, reason) => request('/api/merchant/refunds/' + id + '/reject', { method: 'POST', body: { reason } }),
    confirmReturn: (id) => request('/api/merchant/refunds/' + id + '/confirm-return', { method: 'POST' }),

    /* ---- 管理后台（ADMIN） ---- */
    adminStats: () => request('/api/admin/stats'),
    adminProducts: (params = {}) => request('/api/admin/products' + qs(params)),
    adminAuditProduct: (id, approve, remark) => request('/api/admin/products/' + id + '/audit', { method: 'POST', body: { approve, remark } }),
    adminUsers: (params = {}) => request('/api/admin/users' + qs(params)),
    adminUserStatus: (id, status) => request('/api/admin/users/' + id + '/status', { method: 'POST', body: { status } }),
    adminTags: () => request('/api/admin/tags'),
    adminCreateTag: (payload) => request('/api/admin/tags', { method: 'POST', body: payload }),
    adminUpdateTag: (id, payload) => request('/api/admin/tags/' + id, { method: 'PUT', body: payload }),
    adminDeleteTag: (id) => request('/api/admin/tags/' + id, { method: 'DELETE' }),
    adminHarmonies: () => request('/api/admin/color-harmony'),
    adminCreateHarmony: (payload) => request('/api/admin/color-harmony', { method: 'POST', body: payload }),
    adminUpdateHarmony: (id, payload) => request('/api/admin/color-harmony/' + id, { method: 'PUT', body: payload }),
    adminDeleteHarmony: (id) => request('/api/admin/color-harmony/' + id, { method: 'DELETE' }),
    adminParams: () => request('/api/admin/recommend-params'),
    adminSaveParams: (values) => request('/api/admin/recommend-params', { method: 'PUT', body: { values } }),
    /** 入驻申请 / 商家列表：status 为空表示全部商家 */
    merchantApplications: (params = {}) => request('/api/admin/merchant-applications' + qs(params)),
    auditMerchant: (id, approve, remark) => request('/api/admin/merchant-applications/' + id + '/audit', { method: 'POST', body: { approve, remark } }),
    adminCreateMerchant: (payload) => request('/api/admin/merchants', { method: 'POST', body: payload }),

    /* ---- 风格分区（B9） ---- */
    zones: () => request('/api/zones'),
    zone: (id) => request('/api/zones/' + id),
    zoneProducts: (id, params = {}) => request('/api/zones/' + id + '/products' + qs(params)),
    zoneNewArrivals: (id, params = {}) => request('/api/zones/' + id + '/new-arrivals' + qs(params)),
    followZone: (id) => request('/api/zones/' + id + '/follow', { method: 'POST' }),
    unfollowZone: (id) => request('/api/zones/' + id + '/follow', { method: 'DELETE' }),
    adminZones: () => request('/api/admin/zones'),
    adminCreateZone: (payload) => request('/api/admin/zones', { method: 'POST', body: payload }),
    adminUpdateZone: (id, payload) => request('/api/admin/zones/' + id, { method: 'PUT', body: payload }),
    adminZoneStatus: (id, status) => request('/api/admin/zones/' + id + '/status', { method: 'POST', body: { status } }),
    adminDeleteZone: (id) => request('/api/admin/zones/' + id, { method: 'DELETE' }),
    adminZoneTags: (id, rules) => request('/api/admin/zones/' + id + '/tags', { method: 'PUT', body: { rules } }),

    /* ---- 帮我选投票（B5） ---- */
    createVote: (payload) => request('/api/votes', { method: 'POST', body: payload }),
    myVotes: () => request('/api/votes/mine'),
    vote: (id) => request('/api/votes/' + id),
    ballot: (id, optionId, comment) => request('/api/votes/' + id + '/ballots', { method: 'POST', body: { optionId, comment } }),
    closeVote: (id) => request('/api/votes/' + id + '/close', { method: 'POST' }),

    /* ---- 社区内容闭环（第二批） ---- */
    communityFeed: (params = {}) => request('/api/community/feed' + qs(params)),
    communityPost: (id) => request('/api/community/posts/' + id),
    communityComments: (id) => request('/api/community/posts/' + id + '/comments'),
    myCommunityPosts: (params = {}) => request('/api/community/posts/mine' + qs(params)),
    createCommunityPost: (payload) => request('/api/community/posts', { method: 'POST', body: payload }),
    updateCommunityPost: (id, payload) => request('/api/community/posts/' + id, { method: 'PUT', body: payload }),
    deleteCommunityPost: (id) => request('/api/community/posts/' + id, { method: 'DELETE' }),
    createPostFromOutfit: (outfitId, payload = {}) => request('/api/community/posts/from-outfit/' + outfitId, { method: 'POST', body: payload }),
    likePost: (id) => request('/api/community/posts/' + id + '/like', { method: 'POST' }),
    unlikePost: (id) => request('/api/community/posts/' + id + '/like', { method: 'DELETE' }),
    commentPost: (id, content) => request('/api/community/posts/' + id + '/comments', { method: 'POST', body: { content } }),
    savePostItem: (id, productId) => request('/api/community/posts/' + id + '/items/' + productId + '/save', { method: 'POST' }),
    reportPost: (id, reason) => request('/api/community/posts/' + id + '/report', { method: 'POST', body: { reason } }),
    reportComment: (id, reason) => request('/api/community/comments/' + id + '/report', { method: 'POST', body: { reason } }),
    adminCommunityAudit: (params = {}) => request('/api/admin/community/audit' + qs(params)),
    adminAuditPost: (id, payload) => request('/api/admin/community/audit/' + id, { method: 'POST', body: payload }),
    adminCommunityReports: (params = {}) => request('/api/admin/community/reports' + qs(params)),
    adminHandleReport: (id, payload) => request('/api/admin/community/reports/' + id + '/handle', { method: 'POST', body: payload }),

    /* ---- 玩法层：客观分 / 排行榜 / 挑战 / 徽章 ---- */
    scoreOutfit: (outfitId) => request('/api/scores/outfits/' + outfitId, { method: 'POST' }),
    ranking: (params = {}) => request('/api/scores/ranking' + qs(params)),
    rankedOutfits: (productId) => request('/api/products/' + productId + '/ranked-outfits'),
    rankedOutfitPreview: (outfitId) => request('/api/scores/ranked-outfits/' + outfitId + '/preview'),
    challenges: (status) => request('/api/challenges' + (status ? '?status=' + encodeURIComponent(status) : '')),
    challenge: (id) => request('/api/challenges/' + id),
    challengeAttempt: (id, clothingIds) => request('/api/challenges/' + id + '/attempts', { method: 'POST', body: { clothingIds } }),
    challengeLeaderboard: (id) => request('/api/challenges/' + id + '/leaderboard'),
    adminChallenges: () => request('/api/admin/challenges'),
    adminCreateChallenge: (payload) => request('/api/admin/challenges', { method: 'POST', body: payload }),
    adminUpdateChallenge: (id, payload) => request('/api/admin/challenges/' + id, { method: 'PUT', body: payload }),
    adminChallengeStatus: (id, status) => request('/api/admin/challenges/' + id + '/status', { method: 'POST', body: { status } }),
    adminDeleteChallenge: (id) => request('/api/admin/challenges/' + id, { method: 'DELETE' }),
    myBadges: () => request('/api/badges/mine'),

    /* ---- 搜索联想 ---- */
    suggestProducts: (q) => request('/api/products/suggest' + qs({ q })),

    /* ---- 营销：优惠券 / 满减 / 折扣 / 秒杀 / 拼团 ---- */
    activeCampaigns: (productId) => request('/api/marketing/campaigns' + qs({ productId })),
    claimCoupon: (campaignId) => request('/api/marketing/coupons/' + campaignId + '/claim', { method: 'POST' }),
    myCoupons: () => request('/api/marketing/coupons/mine'),
    merchantCampaigns: () => request('/api/merchant/marketing/campaigns'),
    createCampaign: (payload) => request('/api/merchant/marketing/campaigns', { method: 'POST', body: payload }),
    updateCampaignStatus: (id, status) =>
      request('/api/merchant/marketing/campaigns/' + id + '/status' + qs({ status }), { method: 'PUT' }),

    /* ---- 物流轨迹 ---- */
    orderTraces: (orderId) => request('/api/orders/' + orderId + '/traces'),
    merchantOrderTraces: (orderId) => request('/api/merchant/orders/' + orderId + '/traces'),
    addOrderTrace: (orderId, payload) =>
      request('/api/merchant/orders/' + orderId + '/traces', { method: 'POST', body: payload }),

    /* ---- 问大家 / 客服工单 ---- */
    productQuestions: (productId) => request('/api/products/' + productId + '/questions'),
    askProductQuestion: (productId, question) =>
      request('/api/products/' + productId + '/questions', { method: 'POST', body: { question } }),
    merchantQuestions: () => request('/api/merchant/questions'),
    answerQuestion: (id, content) =>
      request('/api/merchant/questions/' + id + '/answer', { method: 'POST', body: { content } }),
    createTicket: (payload) => request('/api/tickets', { method: 'POST', body: payload }),
    myTickets: () => request('/api/tickets'),
    merchantTickets: (params = {}) => request('/api/merchant/tickets' + qs(params)),
    ticketDetail: (id) => request('/api/tickets/' + id),
    replyTicket: (id, content) => request('/api/tickets/' + id + '/reply', { method: 'POST', body: { content } }),
    closeTicket: (id) => request('/api/tickets/' + id + '/close', { method: 'POST' }),

    /* ---- 草稿 / 复制 / 定时上架 ---- */
    createDraft: (payload) => request('/api/merchant/products/draft', { method: 'POST', body: payload }),
    copyProduct: (id) => request('/api/merchant/products/' + id + '/copy', { method: 'POST' }),
    submitDraft: (id) => request('/api/merchant/products/' + id + '/submit', { method: 'POST' }),
    schedulePublish: (id, publishAt) =>
      request('/api/merchant/products/' + id + '/schedule' + qs({ publishAt }), { method: 'POST' }),
    cancelSchedule: (id) => request('/api/merchant/products/' + id + '/schedule/cancel', { method: 'POST' }),

    /* ---- 报表与漏斗 ---- */
    reportFunnel: (days = 7) => request('/api/merchant/reports/funnel' + qs({ days })),

    /* ---- 上传 ---- */
    uploadBase64: (dataUrl) => request('/api/upload/base64', { method: 'POST', body: { dataUrl } }),
    /** 买家秀视频（mp4/webm/mov，≤20MB），单独给 2 分钟超时 */
    uploadReviewVideo: (file) => {
      const fd = new FormData();
      fd.append('file', file, file.name || 'video');
      return request('/api/upload/video', { method: 'POST', form: fd, timeout: 120000 });
    },
    /** 用户头像：走 /api/user/avatar，保存并返回最新 user 视图 */
    uploadUserAvatar: (file) => {
      const fd = new FormData();
      fd.append('file', file, file.name || 'avatar');
      return request('/api/user/avatar', { method: 'POST', form: fd, timeout: 60000 });
    },
    /** 通用 multipart 上传（用途由 path 决定，后端按用途区分角色） */
    uploadFile: (path, file) => {
      const fd = new FormData();
      fd.append('file', file, file.name || 'image');
      return request(path, { method: 'POST', form: fd, timeout: 30000 });
    },

    /* ---- 通知中心（FR-11，三角色通用） ---- */
    notifications: (params = {}) => request('/api/notifications' + qs(params)),
    notifUnreadCount: () => request('/api/notifications/unread-count'),
    markNotifRead: (id) => request('/api/notifications/' + id + '/read', { method: 'POST' }),
    markAllNotifsRead: (category) => request('/api/notifications/read-all' + qs({ category }), { method: 'POST' }),

    qs,
    ApiError
  };

  global.API = api;
  global.ApiError = ApiError;
})(window);
