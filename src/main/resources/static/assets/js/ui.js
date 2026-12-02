/* ============================================================
   公共 UI：四角色导航、角色守卫、Toast、模态框、字典与格式化
   - NAV_GROUPS 是"角色 → 导航"的唯一真相源：新增页面/调权限只改这里
   - renderNav() 给消费端页面用；renderWorkbenchNav() 给商家/管理后台用
   ============================================================ */
(function (global) {
  /** 角色 → 导航组（GUEST 无衣帽间/订单入口，商家与管理员无购物车角标） */
  const NAV_GROUPS = {
    GUEST: [
      { href: '/index.html', label: '逛商品' }
    ],
    USER: [
      { href: '/index.html', label: '逛商品' },
      { href: '/wardrobe.html', label: '衣帽间' },
      { href: '/orders.html', label: '我的订单' },
      { href: '/profile.html', label: '个人中心' }
    ],
    MERCHANT: [
      { href: '/merchant.html', label: '商家中心' }
    ],
    ADMIN: [
      { href: '/admin.html', label: '管理后台' }
    ]
  };

  /** 娱乐线常驻组：与效率线并列，两类人群互不混流 */
  const NAV_FUN = [
    { href: '/zones.html', label: '分区' },
    { href: '/community.html', label: '社区' },
    { href: '/challenge.html', label: '挑战' },
    { href: '/ranking.html', label: '榜单' },
    { href: '/browse.html', label: '随便逛逛', id: 'navBrowse' }
  ];

  const ROLE_LABEL = { GUEST: '游客', USER: '用户', MERCHANT: '商家', ADMIN: '管理员' };

  /** 角色被拒绝后的回落地 */
  const HOME_BY_ROLE = { USER: '/index.html', MERCHANT: '/merchant.html', ADMIN: '/admin.html', GUEST: '/login.html' };

  const esc = (s) => String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

  /**
   * 安全 URL：只允许站内绝对路径、http(s)、锚点与 data:image；
   * 阻断 javascript: / vbscript: 等可执行协议，避免 href 注入与开放重定向。
   * @param {string} url 原始 URL
   * @returns {string} 安全后的 URL（不合法返回空串）
   */
  function safeUrl(url) {
    const raw = String(url == null ? '' : url).trim();
    if (!raw) return '';
    if (raw.charAt(0) === '/' && raw.charAt(1) !== '/') return raw;   // 站内绝对路径
    if (raw.charAt(0) === '#' || raw.charAt(0) === '?') return raw;   // 锚点 / 查询
    if (/^https?:\/\//i.test(raw)) return raw;
    if (/^data:image\/(png|jpe?g|gif|webp);base64,/i.test(raw)) return raw;
    if (/^blob:/i.test(raw)) return raw;
    return '';
  }

  /** 安全的图片地址（用于 img src），非法地址回退为空串由调用方渲染占位 */
  function safeImg(url) {
    const raw = String(url == null ? '' : url).trim();
    if (!raw) return '';
    if (raw.charAt(0) === '/' && raw.charAt(1) !== '/') return raw;
    if (/^https?:\/\//i.test(raw)) return raw;
    if (/^data:image\/(png|jpe?g|gif|webp);base64,/i.test(raw)) return raw;
    if (/^blob:/i.test(raw)) return raw;
    return '';
  }

  const money = (v) => '¥' + Number(v || 0).toFixed(2).replace(/\.00$/, '');

  const STATUS = {
    PENDING_PAYMENT: ['待付款', 'warn'],
    PAID: ['已付款', 'warn'],
    PENDING_SHIPMENT: ['待发货', 'warn'],
    SHIPPED: ['待收货', ''],
    COMPLETED: ['已完成', 'ok'],
    CANCELLED: ['已取消', 'danger'],
    REFUNDING: ['退款中', 'danger'],
    REFUNDED: ['已退款', 'danger']
  };

  /** 衣物品类 7 值 —— 同步兜底表（TR-2：展示优先走 UI.categoryName()，即后端 /api/products/meta 字典） */
  const CATEGORY = {
    TOP: '上装', BOTTOM: '下装', OUTER: '外套', DRESS: '连衣裙',
    SHOES: '鞋', BAG: '包袋', ACCESSORY: '配饰'
  };
  const SEASON = { SPRING: '春', SUMMER: '夏', AUTUMN: '秋', WINTER: '冬', ALL: '四季' };
  const THICKNESS = { THIN: '薄', MEDIUM: '适中', THICK: '厚' };
  const OCCASION = { COMMUTE: '通勤', CASUAL: '休闲', DATE: '约会', SPORT: '运动', FORMAL: '正装' };
  const ITEM_STATUS = { ACTIVE: '在穿', RETIRED: '已淘汰' };
  const ITEM_SOURCE = { ORDER: '订单入库', MANUAL: '手动录入' };
  /** 商家入驻状态 4 态（NONE 表示从未申请） */
  const APPLY_STATUS = {
    NONE: ['未申请', ''],
    PENDING: ['审核中', 'warn'],
    APPROVED: ['已通过', 'ok'],
    REJECTED: ['已驳回', 'danger'],
    DISABLED: ['已禁用', 'danger']
  };

  /** 颜色码 → 中文名（与后端 color_harmony.color_a 取值一致） */
  const COLOR_NAME = {
    black: '黑色', white: '白色', beige: '米色', navy: '藏蓝', gray: '灰色',
    brown: '棕色', khaki: '卡其', red: '红色', pink: '粉色', blue: '蓝色', green: '绿色'
  };

  /** 颜色码 → 色块十六进制，无图衣物用它 + 品类首字做占位 */
  const COLOR_HEX = {
    black: '#2b2724', white: '#f3eee7', beige: '#e0d0b8', navy: '#2c3a52',
    gray: '#9a9996', brown: '#8a6a4f', khaki: '#c3b294', red: '#b0433f',
    pink: '#e8bfc2', blue: '#5b7fa6', green: '#6f8b6a'
  };

  let mePromise = null;
  let meCache = null;

  /** 品类字典缓存（TR-2：后端 Category 枚举是唯一真相源，前端启动时拉一次 meta） */
  let metaCache = null;
  let metaPromise = null;

  /**
   * 拉取 /api/products/meta 并缓存（失败静默：退回同步兜底表）。
   * @param {boolean} [force] 强制刷新
   */
  function loadMeta(force) {
    if (metaCache && !force) return Promise.resolve(metaCache);
    if (!metaPromise || force) {
      metaPromise = API.meta()
        .then((d) => { metaCache = d; return d; })
        .catch(() => metaCache);
    }
    return metaPromise;
  }

  /**
   * 品类码 → 中文名：优先取后端字典缓存，回退到同步兜底表（TR-2）。
   * @param {string} code 品类码
   */
  function categoryName(code) {
    if (!code) return '未分类';
    if (metaCache && metaCache.categories) {
      const hit = metaCache.categories.find((c) => c.code === code);
      if (hit) return hit.name;
    }
    return CATEGORY[code] || code;
  }

  /** 品类列表 [{code,name}]：优先后端字典，回退兜底表 */
  function categoryList() {
    if (metaCache && metaCache.categories && metaCache.categories.length) {
      return metaCache.categories;
    }
    return Object.keys(CATEGORY).map((c) => ({ code: c, name: CATEGORY[c] }));
  }

  function me() {
    if (!mePromise) {
      mePromise = API.me().then((d) => { meCache = d; return d; }).catch(() => { meCache = null; return null; });
    }
    return mePromise;
  }

  function refreshMe() {
    mePromise = null;
    return me();
  }

  /** 当前角色：未登录一律视为 GUEST */
  async function role() {
    const session = await me();
    const user = session && session.user;
    return user && user.role ? user.role : 'GUEST';
  }

  /* ---------------- 导航 ---------------- */

  function headerHtml(linksHtml, rightHtml, funHtml) {
    return `
      <header class="nav">
        <a class="brand" href="/index.html">衣橱<small>CLOSET·AI</small></a>
        <nav class="nav-links" aria-label="购物线">${linksHtml}</nav>
        ${funHtml ? `<nav class="nav-fun-links" aria-label="娱乐线"><span class="nav-fun-label">逛点别的</span><span class="nav-fun-items">${funHtml}</span></nav>` : ''}
        <div class="nav-right" id="navAuth">${rightHtml}</div>
      </header>`;
  }

  function userBlockHtml(user, currentRole) {
    if (!user) {
      return '<a class="linkbtn" href="/login.html">登录 / 注册</a>';
    }
    const name = esc(user.nickname || user.username);
    // 普通用户只留名字（可点进个人中心），管理员/商家保留身份徽章
    const isUser = currentRole === 'USER';
    const nameTag = isUser
      ? `<a class="user-name user-link" href="/profile.html" title="进入个人中心">${name}</a>`
      : `<span class="user-name">${name}</span>`;
    const badge = isUser
      ? ''
      : `<span class="role-badge role-${String(currentRole || 'guest').toLowerCase()}">${esc(ROLE_LABEL[currentRole] || currentRole)}</span>`;
    return `
      <span class="user-id">
        ${nameTag}
        ${badge}
      </span>
      <button class="linkbtn" id="btnLogout">退出</button>`;
  }

  /** 顶栏通知入口：三角色通用（通知中心只要求登录） */
  function notifBellHtml() {
    return `<a class="notif-bell" href="/notifications.html" id="btnNotif" title="消息通知" aria-label="消息通知">
        <span class="bell-icon" aria-hidden="true"><svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M18 8A6 6 0 0 0 6 8c0 7-3 8-3 8h18s-3-1-3-8"/><path d="M13.7 20a2 2 0 0 1-3.4 0"/></svg></span>
        <span class="badge notif-badge" id="notifBadge" hidden>0</span>
      </a>`;
  }

  function bindLogout() {
    const btn = document.getElementById('btnLogout');
    if (!btn) return;
    btn.onclick = async () => {
      try { await API.logout(); } catch (e) { /* 登出失败也继续跳转，避免卡住 */ }
      refreshMe();
      toast('已退出登录');
      setTimeout(() => { location.href = '/index.html'; }, 500);
    };
  }

  function currentPath() {
    return location.pathname === '/' ? '/index.html' : location.pathname;
  }

  /**
   * 消费端导航：按当前角色取 NAV_GROUPS 中的一组渲染。
   * @returns {Promise<Object|null>} 会话对象（未登录时为 null）
   */
  async function renderNav() {
    const host = document.getElementById('nav');
    if (!host) return null;
    // TR-2：会话与品类字典并行拉取，页面渲染时字典已就绪
    const session = await Promise.all([me(), loadMeta()]).then((r) => r[0]);
    const user = session && session.user;
    const currentRole = user && user.role ? user.role : 'GUEST';
    const path = currentPath();
    const group = NAV_GROUPS[currentRole] || NAV_GROUPS.GUEST;
    // 效率组：只包一层，既有 a 的 id/class/DOM 顺序与角标逻辑完全不动
    const links = '<span class="nav-efficiency">'
      + group.map((it) =>
        `<a href="${it.href}" class="${path === it.href ? 'active' : ''}">${esc(it.label)}</a>`).join('')
      + '</span>';
    const funLinks = NAV_FUN.map((it) =>
      `<a href="${it.href}"${it.id ? ` id="${it.id}"` : ''} class="${path === it.href ? 'active' : ''}">${esc(it.label)}</a>`).join('');

    const right = [];
    // 购物车 / 收藏角标只对普通用户展示：商家/管理员账号不参与购买
    if (currentRole === 'USER') {
      right.push('<a class="cart-pill" href="/cart.html">购物车 <span class="badge" id="cartBadge">0</span></a>');
      right.push('<a class="wish-pill" href="/wishlist.html" title="我的收藏" aria-label="我的收藏"><svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true"><path d="M12 21s-7.5-4.7-9.7-9.2C.6 8.3 2.3 4.5 5.9 4c2-.3 3.9.6 5 2.2C12 4.6 13.9 3.7 15.9 4c3.6.5 5.3 4.3 3.6 7.8C19.5 16.3 12 21 12 21z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/></svg><span class="wish-label">收藏</span><span class="badge" id="wishBadge">0</span></a>');
    }
    // 通知铃铛：登录用户可见（游客不显示）
    if (user) {
      right.push(notifBellHtml());
    }
    right.push(userBlockHtml(user, currentRole));

    host.innerHTML = headerHtml(links, right.join(''), funLinks);
    host.setAttribute('data-role', currentRole);
    document.body.setAttribute('data-role', currentRole);
    bindLogout();
    if (currentRole === 'USER') { loadCartBadge(); loadWishBadge(); }
    if (user) loadNotifBadge();
    return session;
  }

  /**
   * 工作台导航（商家中心 / 管理后台）：只有标题 + 账号 + 退出，
   * 不含消费者导航项与购物车角标，避免 B 端误入 C 端流程。
   */
  async function renderWorkbenchNav(title) {
    const host = document.getElementById('nav');
    if (!host) return null;
    const session = await Promise.all([me(), loadMeta()]).then((r) => r[0]);
    const user = session && session.user;
    const currentRole = user && user.role ? user.role : 'GUEST';
    const tag = title || (currentRole === 'ADMIN' ? '管理后台' : '商家中心');

    host.innerHTML = headerHtml(
      `<span style="font-size:13px;color:var(--muted);padding:0 12px;letter-spacing:.06em">${esc(tag)}</span>`,
      userBlockHtml(user, currentRole)
    );
    const navLinks = host.querySelector('.nav-links');
    if (navLinks) navLinks.setAttribute('data-workbench', '1');
    host.setAttribute('data-role', currentRole);
    document.body.setAttribute('data-role', currentRole);
    bindLogout();
    // 通知铃铛：工作台同样可见（三角色通用）
    const rightHost = host.querySelector('.nav-right');
    if (rightHost && user) {
      rightHost.insertAdjacentHTML('afterbegin', notifBellHtml());
      loadNotifBadge();
    }
    return session;
  }

  /* ---------------- 角色守卫 ---------------- */

  /**
   * 页面级角色守卫：角色不在白名单时提示并跳转，返回 null 让调用方中断渲染。
   * @param {string[]} allowedRoles 允许访问的角色列表，如 ['USER']
   * @returns {Promise<Object|null>} 通过时返回会话对象
   */
  async function guard(allowedRoles) {
    const allowed = Array.isArray(allowedRoles) ? allowedRoles : [allowedRoles];
    const session = await me();
    const user = session && session.user;
    const currentRole = user && user.role ? user.role : 'GUEST';
    if (allowed.includes(currentRole)) {
      return session;
    }
    if (currentRole === 'GUEST') {
      toast('请先登录后再访问', 'error');
      setTimeout(() => {
        location.href = '/login.html?from=' + encodeURIComponent(location.pathname + location.search);
      }, 700);
    } else {
      toast('当前账号（' + (ROLE_LABEL[currentRole] || currentRole) + '）无权访问该页面，正在返回', 'error');
      setTimeout(() => { location.href = HOME_BY_ROLE[currentRole] || '/index.html'; }, 900);
    }
    return null;
  }

  /** 40100 / 40300：清掉登录态（服务端 Cookie）并回登录页 */
  function relogin(message) {
    toast(message || '登录状态已失效，请重新登录', 'error');
    const jump = () => {
      location.href = '/login.html?from=' + encodeURIComponent(location.pathname + location.search);
    };
    API.logout().then(jump).catch(jump);
  }

  /**
   * 统一处理接口错误：登录失效跳登录页并携带回跳地址；
   * 权限不足 / 状态冲突 / 限流给出可操作文案，不做裸错误码回显。
   * @returns {boolean} true 表示已跳转登录页
   */
  function handleApiError(err) {
    const code = err && err.code;
    const msg = (err && err.message) || '';
    if (code === 40100) {
      relogin(msg || '请先登录');
      return true;
    }
    if (code === 40300) {
      // 越权 ≠ 登录失效：不能清 Cookie，也不能把商家踢回登录页
      toast(msg ? msg + '（如需操作请使用具备该权限的账号）' : '当前账号没有权限执行该操作', 'error');
      return false;
    }
    if (code === 40900) {
      toast(msg ? msg + '，请刷新后重试' : '操作冲突，请刷新后重试', 'error');
      return false;
    }
    if (code === 42900) {
      toast(msg || '操作过于频繁，请稍后再试', 'error');
      return false;
    }
    toast(msg || '请求失败，请稍后再试', 'error');
    return false;
  }

  /* ---------------- 角标 / Toast / 模态框 ---------------- */

  async function loadCartBadge() {
    const badge = document.getElementById('cartBadge');
    if (!badge) return;
    try {
      const cart = await API.cart();
      badge.textContent = cart.count || 0;
      badge.style.display = cart.count ? 'inline-block' : 'none';
    } catch (e) { /* 未登录 / 非 USER 时静默 */ }
  }

  /** 收藏角标：取收藏数量，为 0 时隐藏 */
  async function loadWishBadge() {
    const badge = document.getElementById('wishBadge');
    if (!badge) return;
    try {
      const list = await API.wishlist();
      const count = Array.isArray(list) ? list.length : 0;
      badge.textContent = count > 99 ? '99+' : String(count);
      badge.hidden = count <= 0;
    } catch (e) { /* 未登录 / 非 USER 时静默 */ }
  }

  /** 通知未读角标：>99 显示 99+，为 0 时隐藏 */
  async function loadNotifBadge() {
    const badge = document.getElementById('notifBadge');
    if (!badge) return;
    try {
      const data = await API.notifUnreadCount();
      const total = (data && data.total) || 0;
      badge.textContent = total > 99 ? '99+' : String(total);
      badge.hidden = total <= 0;
    } catch (e) { /* 未登录时静默 */ }
  }

  let toastTimer = null;
  function toast(message, type) {
    let el = document.getElementById('toast');
    if (!el) {
      el = document.createElement('div');
      el.id = 'toast';
      el.className = 'toast';
      document.body.appendChild(el);
    }
    el.textContent = message;
    el.className = 'toast show' + (type === 'error' ? ' err' : '');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { el.className = 'toast'; }, 2400);
  }

  /* ---------------- 模态框（可访问性：role/aria/焦点管理/ESC 关闭） ---------------- */

  let lastFocused = null;

  function modal(html, onMount) {
    let mask = document.getElementById('modalMask');
    if (!mask) {
      mask = document.createElement('div');
      mask.id = 'modalMask';
      mask.className = 'modal-mask';
      mask.setAttribute('role', 'dialog');
      mask.setAttribute('aria-modal', 'true');
      document.body.appendChild(mask);
      mask.addEventListener('click', (e) => { if (e.target === mask) close(); });
      document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape' && mask.classList.contains('show')) close();
      });
    }
    lastFocused = document.activeElement;
    mask.innerHTML = `<div class="modal" role="document">${html}</div>`;
    mask.classList.add('show');
    // 焦点移入弹窗，便于键盘操作；关闭后归还给触发元素
    const focusable = mask.querySelector('input, select, textarea, button, [tabindex]');
    if (focusable && typeof focusable.focus === 'function') {
      try { focusable.focus(); } catch (e) { /* jsdom 下部分元素不可聚焦，忽略 */ }
    }
    if (onMount) onMount(mask);
    return mask;
  }

  function close() {
    const mask = document.getElementById('modalMask');
    if (mask) mask.classList.remove('show');
    if (lastFocused && typeof lastFocused.focus === 'function') {
      try { lastFocused.focus(); } catch (e) { /* 忽略 */ }
      lastFocused = null;
    }
  }

  /* ---------------- 写操作忙态（loading / disabled / 失败可重试） ---------------- */

  /**
   * 把按钮切到忙态：禁用 + 文案替换，返回恢复函数。
   * @param {HTMLElement} btn 按钮
   * @param {string} [busyText] 忙态文案
   * @returns {Function} 恢复函数
   */
  function busy(btn, busyText) {
    if (!btn) return () => {};
    const oldText = btn.textContent;
    const oldDisabled = btn.disabled;
    btn.disabled = true;
    btn.setAttribute('aria-busy', 'true');
    if (busyText) btn.textContent = busyText;
    return () => {
      btn.disabled = oldDisabled;
      btn.removeAttribute('aria-busy');
      if (busyText) btn.textContent = oldText;
    };
  }

  /**
   * 包装写操作：自动进入忙态、失败后恢复可点（可重试）、统一错误提示。
   * @param {HTMLElement} btn 触发按钮
   * @param {Function} fn 异步业务函数
   * @param {string} [busyText] 忙态文案
   */
  async function withBusy(btn, fn, busyText) {
    const restore = busy(btn, busyText);
    try {
      return await fn();
    } catch (err) {
      if (err && err.aborted) return undefined;
      handleApiError(err);
      return undefined;
    } finally {
      restore();
    }
  }

  function confirm(text, okText = '确定') {
    return new Promise((resolve) => {
      modal(`
        <h3>请确认</h3>
        <p class="sub">${esc(text)}</p>
        <div class="modal-foot">
          <button class="btn btn-ghost" id="mCancel">取消</button>
          <button class="btn btn-rose" id="mOk">${esc(okText)}</button>
        </div>`, (mask) => {
        mask.querySelector('#mCancel').onclick = () => { close(); resolve(false); };
        mask.querySelector('#mOk').onclick = () => { close(); resolve(true); };
      });
    });
  }

  function statusPill(status) {
    const [text, cls] = STATUS[status] || [status, ''];
    return `<span class="status-pill ${cls}">${esc(text)}</span>`;
  }

  function applyStatusPill(status) {
    const [text, cls] = APPLY_STATUS[status || 'NONE'] || [status || '未申请', ''];
    return `<span class="status-pill ${cls}">${esc(text)}</span>`;
  }

  function skeletonGrid(n = 8) {
    return `<div class="loading-row">${Array.from({ length: n }).map(() => '<div class="skeleton"></div>').join('')}</div>`;
  }

  function requireLogin(message) {
    toast(message || '请先登录', 'error');
    setTimeout(() => location.href = '/login.html?from=' + encodeURIComponent(location.pathname + location.search), 700);
  }

  /* ---------------- 展示小工具 ---------------- */

  const categoryLabel = (c) => categoryName(c);
  const colorLabel = (c) => COLOR_NAME[String(c || '').toLowerCase()] || c || '未填色';
  const colorHex = (code) => COLOR_HEX[String(code || '').toLowerCase()] || '#d9d3cb';

  /**
   * 空态三段式（D-2 统一规范）：图标 + 主标题（说明为空）+ 副标题（为什么空）+ 行动按钮。
   * @param {string} title 主标题
   * @param {string} desc 副标题
   * @param {string} [actionHtml] 行动按钮 HTML
   */
  function empty(title, desc, actionHtml) {
    return `<div class="empty-block">
        <div class="empty-mark" aria-hidden="true">✧</div>
        <div class="empty-title">${esc(title || '这里还空着')}</div>
        ${desc ? `<div class="empty-desc">${esc(desc)}</div>` : ''}
        ${actionHtml ? `<div class="empty-action">${actionHtml}</div>` : ''}
      </div>`;
  }

  /**
   * 错误态（D-2 统一规范）：浅红提示条 + 具体原因 + 重试按钮。
   * @param {string} message 具体原因（不裸露错误码）
   * @param {Function} [retryFn] 点击"重试"时执行
   */
  function error(message, retryFn) {
    return `<div class="error-bar">
        <span>${esc(message || '服务暂时不可用，请稍后再试')}</span>
        ${retryFn ? '<button class="linkbtn error-retry" type="button">重试</button>' : ''}
      </div>`;
  }

  /** 把 error() 渲染出的提示条挂上重试行为 */
  function bindErrorRetry(root, retryFn) {
    if (!root || !retryFn) return;
    const btn = root.querySelector('.error-retry');
    if (btn) btn.onclick = () => retryFn();
  }

  /**
   * 无图衣物的色块占位：主色底 + 品类首字。
   * @param {Object} item 衣物/商品对象，读 colorCode 与 category
   * @param {string} [extraStyle] 追加的内联样式
   */
  function swatch(item, extraStyle) {
    const cat = (item && item.category) || '';
    const label = (categoryName(cat) || '衣').slice(0, 1);
    const bg = colorHex(item && item.colorCode);
    const dark = ['black', 'navy', 'brown', 'red', 'blue', 'green', 'gray'].includes(String((item && item.colorCode) || '').toLowerCase());
    return `<div class="item-swatch" style="background:${bg};color:${dark ? '#fff' : 'var(--ink-soft)'};${extraStyle || ''}">
        <span>${esc(label)}</span>
      </div>`;
  }

  /** 有图用图，无图用色块占位 */
  function itemMedia(item, alt) {
    if (item && item.imageUrl) {
      return `<img src="${esc(safeImg(item.imageUrl))}" alt="${esc(alt || item.name || '')}" loading="lazy">`;
    }
    return swatch(item);
  }

  /**
   * 图册/封面图 HTML：主图 + 缩略图条；全部 URL 走 safeImg + esc，加载失败回退占位。
   * @param {Array<Object>} images [{id,url,sortOrder}]
   * @param {string} coverUrl 兼容字段（老商品无图册时使用）
   * @param {string} name 商品名（占位文案）
   */
  function galleryHtml(images, coverUrl, name) {
    const list = [];
    (Array.isArray(images) ? images : []).forEach((im) => {
      const u = safeImg(im && im.url);
      if (u) list.push({ id: im.id, url: u });
    });
    if (!list.length) {
      const c = safeImg(coverUrl);
      if (c) list.push({ id: null, url: c });
    }
    if (!list.length) {
      return `<div class="detail-media pd-media"><div class="pd-media-ph" role="img" aria-label="${esc(name || '商品图')}">暂无图片</div></div>`;
    }
    const main = list[0];
    const thumbs = list.length > 1
      ? `<div class="pd-thumbs" id="pdThumbs" role="listbox" aria-label="商品图片列表">${list.map((im, i) => `
          <button type="button" class="pd-thumb${i === 0 ? ' on' : ''}" role="option" aria-selected="${i === 0}"
                  data-img-id="${im.id === null ? '' : esc(String(im.id))}" data-url="${esc(im.url)}"
                  aria-label="查看第 ${i + 1} 张商品图">
            <img src="${esc(im.url)}" alt="" loading="lazy">
          </button>`).join('')}</div>`
      : '';
    return `<div class="detail-media pd-media">
        <div class="pd-main-img" id="pdMainImg">
          <img id="pdMainImgEl" src="${esc(main.url)}" alt="${esc(name || '商品图')}">
        </div>
        ${thumbs}
      </div>`;
  }

  global.UI = {
    /* 导航与守卫 */
    NAV_GROUPS, NAV_FUN, ROLE_LABEL, renderNav, renderWorkbenchNav, guard, relogin, handleApiError,
    /* 会话 */
    me, refreshMe, role,
    /* 通用 */
    esc, safeUrl, safeImg, money, toast, modal, close, confirm, statusPill, applyStatusPill,
    loadCartBadge, loadWishBadge, loadNotifBadge, skeletonGrid, requireLogin,
    /* 三态文案（D-2） */
    empty, error, bindErrorRetry,
    /* 写操作忙态 */
    busy, withBusy,
    /* 图册 */
    galleryHtml,
    /* 字典 */
    CATEGORY, SEASON, THICKNESS, OCCASION, ITEM_STATUS, ITEM_SOURCE, APPLY_STATUS, COLOR_HEX, COLOR_NAME, STATUS,
    loadMeta, categoryName, categoryList, categoryLabel, colorLabel, colorHex, swatch, itemMedia
  };

  /* ---------------- 全局异常兜底 ---------------- */
  // 目标：任何未捕获异常 / 未处理 Promise 拒绝都给出用户可见提示，
  // 但不调用 console.error（页面零控制台错误是回归断言之一），也不重复弹窗。
  (function installGlobalErrorGuard() {
    if (global.__uiErrorGuardInstalled) return;
    global.__uiErrorGuardInstalled = true;
    let lastMessage = '';
    let lastAt = 0;
    const report = (message) => {
      const text = String(message || '页面出现异常，请刷新后重试').slice(0, 120);
      const now = Date.now();
      if (text === lastMessage && now - lastAt < 3000) return;   // 去抖，避免刷屏
      lastMessage = text;
      lastAt = now;
      try { toast(text, 'error'); } catch (e) { /* toast 不可用则静默 */ }
    };
    global.addEventListener('error', (e) => {
      // 资源加载失败（img/script）不视为脚本异常，避免误报
      const target = e && e.target;
      if (target && target !== global && target.tagName) return;
      report(e && e.message);
    });
    global.addEventListener('unhandledrejection', (e) => {
      const reason = e && e.reason;
      if (reason && reason.aborted) return;      // 主动取消的请求不算错误
      report((reason && reason.message) || '请求未完成，请稍后重试');
    });
  })();
})(window);

/* ============================================================
   AI 尺码与搭配顾问：全局悬浮窗（所有页面均引入本文件）
   - 只调用只读接口 /api/ai/chat，不接触下单/退款
   - 数据卡片由后端 Tool 结果渲染，AI 文案仅作说明
   ============================================================ */
(function (global) {
  if (global.__aiAdvisorMounted) return;
  global.__aiAdvisorMounted = true;

  const esc = global.UI.esc;
  const money = (v) => (v === null || v === undefined || v === '' ? '—' : '¥' + Number(v).toFixed(2));

  function template() {
    return `
      <div id="aiAdvisorFab" class="ai-fab" role="button" tabindex="0" aria-label="AI 尺码与搭配顾问">
        <span class="ai-fab-mark">AI</span><span class="ai-fab-label">尺码顾问</span>
      </div>
      <section id="aiAdvisorPanel" class="ai-panel" aria-label="AI 尺码与搭配顾问" hidden>
        <header class="ai-head">
          <div><strong>AI 尺码与搭配顾问</strong><small>仅查商品库 · 不越权下单</small></div>
          <button type="button" class="ai-close" aria-label="关闭">×</button>
        </header>
        <div class="ai-log" id="aiAdvisorLog">
          <div class="ai-msg ai-bot"><div class="ai-bubble"><div class="ai-text">你好，告诉我身高/体重和想找的风格，例如「165/52 通勤裙」。</div></div></div>
        </div>
        <div class="ai-quick">
          <button type="button" data-q="165/52 通勤裙">165/52 通勤裙</button>
          <button type="button" data-q="推荐外套 170/55">外套 170/55</button>
        </div>
        <form class="ai-form" id="aiAdvisorForm">
          <input id="aiAdvisorInput" maxlength="200" autocomplete="off" placeholder="例如：165/52 通勤裙">
          <button type="submit" id="aiAdvisorSend">发送</button>
        </form>
      </section>`;
  }

  function mount() {
    if (document.getElementById('aiAdvisorFab')) return;
    document.body.insertAdjacentHTML('beforeend', template());
    const fab = document.getElementById('aiAdvisorFab');
    const panel = document.getElementById('aiAdvisorPanel');
    const log = document.getElementById('aiAdvisorLog');
    const form = document.getElementById('aiAdvisorForm');
    const input = document.getElementById('aiAdvisorInput');
    const sendBtn = document.getElementById('aiAdvisorSend');

    function toggle(open) {
      panel.hidden = !open;
      fab.classList.toggle('on', open);
      if (open) input.focus();
    }
    fab.addEventListener('click', () => toggle(panel.hidden));
    fab.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') toggle(panel.hidden); });
    panel.querySelector('.ai-close').addEventListener('click', () => toggle(false));
    panel.querySelectorAll('.ai-quick button').forEach((b) => b.addEventListener('click', () => {
      input.value = b.dataset.q;
      form.requestSubmit();
    }));

    function add(role, text, extra) {
      const msg = document.createElement('div');
      msg.className = 'ai-msg ai-' + (role === 'user' ? 'user' : 'bot');
      const bubble = document.createElement('div');
      bubble.className = 'ai-bubble';
      bubble.innerHTML = '<div class="ai-text">' + esc(text) + '</div>' + (extra || '');
      msg.appendChild(bubble);
      log.appendChild(msg);
      log.scrollTop = log.scrollHeight;
      return msg;
    }

    function productCards(products) {
      if (!Array.isArray(products) || !products.length) return '';
      return '<div class="ai-cards">' + products.slice(0, 3).map((p) => `
        <a class="ai-card" href="/product.html?id=${encodeURIComponent(p.id)}">
          ${p.coverUrl ? `<img src="${esc(p.coverUrl)}" alt="">` : '<span class="ai-card-ph">服饰</span>'}
          <span class="ai-card-info"><b>${esc(p.name || '')}</b><em>${esc(p.categoryName || '')} · ${money(p.price)}</em></span>
        </a>`).join('') + '</div>';
    }

    function sizeCard(size) {
      if (!size || size.error || !size.sizeLabel) return '';
      return `<div class="ai-size-card"><b>尺码工具结果</b>：${esc(size.sizeLabel)} 码`
        + ` · ${esc(size.fitLabel || size.fitStatus || '匹配')}`
        + (size.degrade ? '（通用推荐，补三围可精准）' : '') + '</div>';
    }

    async function send(text) {
      const value = String(text || '').trim();
      if (!value || sendBtn.disabled) return;
      add('user', value);
      input.value = '';
      sendBtn.disabled = true;
      sendBtn.textContent = '…';
      // 等待态：先占位，模型返回后移除，避免"看起来没反应"
      const pending = add('bot', '正在查商品与尺码…');
      try {
        const data = await global.API.aiChat(value);
        pending.remove();
        const degraded = !!(data && data.fallback);
        const extra = (degraded ? '<div class="ai-fallback">降级模式 · 以工具结果为准</div>' : '')
          + productCards(data && data.products) + sizeCard(data && data.size);
        add('bot', (data && data.answer) || 'AI顾问暂忙，请使用普通搜索。', extra);
      } catch (err) {
        pending.remove();
        const code = err && err.code;
        const msg = code === 42900 ? '提问太频繁了，请稍后再试。'
          : code === 40100 ? '请先登录后再使用 AI 顾问。'
          : 'AI顾问暂忙，请使用普通搜索。';
        add('bot', msg);
      } finally {
        sendBtn.disabled = false;
        sendBtn.textContent = '发送';
      }
    }

    form.addEventListener('submit', (e) => { e.preventDefault(); send(input.value); });
    toggle(false);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', mount);
  else mount();
})(window);
