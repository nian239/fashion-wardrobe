/* ============================================================
   QA 独立页面层验证（jsdom 真跑页面脚本）—— H 段
   与 scripts/uicheck.js 互补：本脚本专门覆盖
     - 四角色 × 受保护页面（wardrobe/orders/cart/profile/merchant/admin）的 URL 直访拦截
     - 商家/管理员导航不得出现消费者入口与购物车角标
     - 每页控制台零报错
     - 衣橱三 tab / 无图色块 / 四区画布；商家 5 面板 / 概览数字 / 筛选 chips / 发货按钮；
       管理后台 7 面板 / 待审列表 / 商家列表
   用法：
     NODE_PATH=E:/code/.toolchain/uicheck/node_modules node scripts/qa-uicheck.js [baseUrl]
   ============================================================ */
const { JSDOM, VirtualConsole } = require('jsdom');

const BASE = process.argv[2] || 'http://127.0.0.1:8080';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** 登录并取 fashion_token Cookie（HttpOnly，必须从 Set-Cookie 读） */
async function token(username, password = '123456') {
  const res = await fetch(BASE + '/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password })
  });
  const body = await res.json();
  if (!body || body.code !== 0) throw new Error('login failed: ' + username + ' -> ' + JSON.stringify(body));
  const raw = typeof res.headers.getSetCookie === 'function'
    ? res.headers.getSetCookie()
    : [res.headers.get('set-cookie') || ''];
  const hit = raw.find((c) => c && c.indexOf('fashion_token=') === 0);
  if (!hit) throw new Error('no token cookie for ' + username);
  return hit.split(';')[0];
}

/** 加载页面并在 jsdom 中执行脚本，收集运行时错误 */
async function open(page, cookie, act) {
  const html = await (await fetch(BASE + '/' + page.split('?')[0])).text();
  const errors = [];
  const vc = new VirtualConsole();
  vc.on('jsdomError', (e) => {
    // UI 断言纪律：不检查 CSS/视觉；jsdom 对现代 CSS 的解析告警不算功能错误
    if (!/Not implemented|Could not parse CSS stylesheet/.test(String(e && e.message))) errors.push('[jsdomError] ' + e.message);
  });
  const dom = new JSDOM(html, {
    url: BASE + '/' + page,
    runScripts: 'dangerously',
    resources: 'usable',
    pretendToBeVisual: true,
    virtualConsole: vc,
    beforeParse(window) {
      window.fetch = (input, init) => {
        const url = typeof input === 'string' ? input : input.url;
        const opts = Object.assign({}, init || {});
        opts.headers = Object.assign({}, opts.headers || {}, cookie ? { Cookie: cookie } : {});
        return fetch(new URL(url, BASE).toString(), opts);
      };
      window.AbortController = AbortController;
      window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
      window.HTMLCanvasElement.prototype.getContext = () => ({
        createLinearGradient: () => ({ addColorStop() {} }),
        fillRect() {}, fillText() {}, beginPath() {}, moveTo() {}, lineTo() {}, stroke() {},
        arcTo() {}, closePath() {}, save() {}, restore() {}, clip() {}, drawImage() {},
        set fillStyle(v) {}, set font(v) {}, set shadowColor(v) {}, set shadowBlur(v) {},
        set shadowOffsetY(v) {}, set strokeStyle(v) {}, set lineWidth(v) {}, set textAlign(v) {}
      });
      window.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/png;base64,AAAA';
      window.console.error = (...a) => errors.push('[console.error] ' + a.join(' ').slice(0, 240));
      window.addEventListener('error', (e) => errors.push('[error] ' + e.message));
      window.addEventListener('unhandledrejection', (e) => errors.push('[rejection] ' + e.reason));
    }
  });
  await sleep(2800);
  if (act) { await act(dom.window.document); await sleep(1500); }
  return { dom, errors };
}

/* ---------------- 断言工具 ---------------- */
const navRole = (d) => {
  const nav = d.getElementById('nav');
  return nav && nav.dataset ? nav.dataset.role : '';
};
const navLinks = (d) => d.querySelectorAll('.nav-links a').length;
const navLabels = (d) => Array.from(d.querySelectorAll('.nav-links a')).map((a) => a.textContent.trim()).join('|');
const consumerLinks = (d) => ['/wardrobe.html', '/orders.html', '/profile.html', '/cart.html']
  .filter((h) => d.querySelector('.nav-links a[href="' + h + '"]')).length;
const hasCartBadge = (d) => (d.getElementById('cartBadge') ? 'yes' : 'no');
const toastText = (d) => {
  const el = d.getElementById('toast');
  return el ? (el.textContent || '').trim() : '';
};
const count = (d, sel) => d.querySelectorAll(sel).length;
const text = (d, id) => {
  const el = d.getElementById(id);
  return el ? (el.textContent || '').trim() : '';
};
const truthyText = (d, sel) => {
  const nodes = Array.from(d.querySelectorAll(sel));
  return nodes.length > 0 && nodes.every((n) => (n.textContent || '').trim().length > 0) ? 'yes' : 'no';
};

/** 为 UI 投票用例准备一个全新创建者（避开 24h 创建限流） */
async function ensureVote() {
  const uname = 'qa_ui_' + String(Date.now()).slice(-9);
  await fetch(BASE + '/api/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: uname, password: '123456', nickname: 'QA UI' })
  });
  const cookie = await token(uname);
  const res = await fetch(BASE + '/api/votes', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: cookie },
    body: JSON.stringify({
      title: 'QA UI vote', question: 'pick one',
      options: [
        { sourceType: 'PRODUCT', sourceId: 1, optionLabel: 'A' },
        { sourceType: 'PRODUCT', sourceId: 2, optionLabel: 'B' }
      ]
    })
  });
  const j = await res.json();
  if (!j || j.code !== 0) throw new Error('ensureVote failed: ' + JSON.stringify(j));
  return { cookie, voteId: j.data.id };
}

/** 社区第二批：准备一条已过审的 SHARE 帖，供内容流/详情/我的发帖页断言 */
async function ensureCommunity() {
  const cookie = await token('user1');
  const title = 'QA_UI_COMMUNITY_' + String(Date.now()).slice(-8);
  const res = await fetch(BASE + '/api/community/posts', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: cookie },
    body: JSON.stringify({
      title,
      content: 'qa ui community body',
      coverUrl: null,
      postType: 'SHARE',
      zoneId: 1,
      productIds: [1]
    })
  });
  const j = await res.json();
  if (!j || j.code !== 0) throw new Error('ensureCommunity failed: ' + JSON.stringify(j));
  if (j.data.auditStatus === 'PENDING') {
    const admin = await token('admin');
    const audit = await fetch(BASE + '/api/admin/community/audit/' + j.data.id, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: admin },
      body: JSON.stringify({ approve: true, remark: 'qa ui' })
    });
    const aj = await audit.json();
    if (!aj || aj.code !== 0) throw new Error('ensureCommunity audit failed: ' + JSON.stringify(aj));
  }
  return { cookie, postId: j.data.id, title };
}

/** 新增方向第一批：分区页 / 投票页 / 三处发起入口（只断言元素与可触发，不查样式） */
function extraCases(voteId) {
  return [
    {
      name: 'J1 zones.html · 游客', page: 'zones.html', role: null,
      checks: [
        { label: '导航角色=GUEST', fn: navRole, expect: 'GUEST' },
        { label: '分区卡片不少于5个', fn: (d) => (count(d, '#zoneGrid .zone-card') >= 5 ? 'yes' : 'no'), expect: 'yes' },
        { label: '分区链接指向详情', fn: (d) => (count(d, '#zoneGrid a[href^="/zone.html?id="]') >= 5 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J2 zone.html?id=1 · USER', page: 'zone.html?id=1', role: 'USER',
      checks: [
        { label: '分区名称已回填', fn: (d) => (text(d, 'zoneName').length > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '商品/上新两个Tab', fn: (d) => count(d, '#zoneTabs button'), expect: 2 },
        { label: '分区商品已渲染', fn: (d) => (count(d, '#zoneList .zone-product') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '关注按钮存在', fn: (d) => (d.getElementById('btnZoneFollow') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J3 zone.html?id=1 · 关注可触发', page: 'zone.html?id=1', role: 'USER',
      act: async (d) => {
        d.__followBefore = d.getElementById('btnZoneFollow').dataset.followed;
        d.getElementById('btnZoneFollow').click();
      },
      checks: [
        { label: '关注状态可切换', fn: (d) => (d.getElementById('btnZoneFollow').dataset.followed !== d.__followBefore ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J4 zone.html?id=1 · 上新Tab', page: 'zone.html?id=1', role: 'USER',
      act: async (d) => { d.querySelector('#zoneTabs [data-tab="arrivals"]').click(); },
      checks: [
        { label: '上新Tab有商品', fn: (d) => (count(d, '#zoneList .zone-product') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J5 vote.html · USER', page: 'vote.html?id=' + voteId, role: 'USER',
      checks: [
        { label: '投票标题已回填', fn: (d) => (text(d, 'voteTitle').length > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '选项数=2', fn: (d) => count(d, '#voteOptions .vote-option'), expect: 2 },
        { label: '建议流容器存在', fn: (d) => (d.getElementById('ballotList') ? 'yes' : 'no'), expect: 'yes' },
        { label: '投票按钮存在', fn: (d) => (d.getElementById('btnSubmitBallot') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J6 vote.html · 投票与建议', page: 'vote.html?id=' + voteId, role: 'USER',
      act: async (d) => {
        d.querySelector('#voteOptions .vote-option').click();
        d.getElementById('ballotComment').value = 'QA UI advice';
        d.getElementById('btnSubmitBallot').click();
      },
      checks: [
        { label: '票数已回填', fn: (d) => (d.querySelector('#voteOptions .vote-count').dataset.count === '1' ? 'yes' : 'no'), expect: 'yes' },
        { label: '建议流显示文字', fn: (d) => ((d.getElementById('ballotList').textContent || '').indexOf('QA UI advice') >= 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J7 商品详情发起入口', page: 'product.html?id=1', role: 'USER',
      act: async (d) => { d.getElementById('btnHelpVoteProduct').click(); },
      checks: [
        { label: '发起弹窗可打开', fn: (d) => (d.getElementById('voteTitle') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J8 收藏页发起入口', page: 'wishlist.html', role: 'USER',
      act: async (d) => {
        const b = d.querySelector('.wl-card [data-act="vote"]');
        if (b) b.click();
      },
      checks: [
        { label: '收藏卡片入口存在', fn: (d) => (count(d, '.wl-card [data-act="vote"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '发起弹窗可打开', fn: (d) => (d.getElementById('voteTitle') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'J9 衣橱衣物发起入口', page: 'wardrobe.html', role: 'USER',
      act: async (d) => {
        const b = d.querySelector('#itemGrid [data-op="vote"]');
        if (b) b.click();
      },
      checks: [
        { label: '衣物卡片入口存在', fn: (d) => (count(d, '#itemGrid [data-op="vote"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '发起弹窗可打开', fn: (d) => (d.getElementById('voteTitle') ? 'yes' : 'no'), expect: 'yes' }
      ]
    }
  ];
}

/** 社区第二批：内容流 / 详情 / 发帖入口 / 我的发帖（只查元素、可触发、回填） */
function communityCases(postId, title) {
  return [
    {
      name: 'K1 index.html · 娱乐线社区入口', page: 'index.html', role: null,
      checks: [
        { label: '分区入口仍在', fn: (d) => (d.getElementById('heroZones') ? 'yes' : 'no'), expect: 'yes' },
        { label: '社区入口与分区同层', fn: (d) => {
          const zones = d.getElementById('heroZones');
          const com = d.getElementById('heroCommunity');
          return zones && com && com.getAttribute('href') === '/community.html'
            && zones.parentElement === com.parentElement ? 'yes' : 'no';
        }, expect: 'yes' }
      ]
    },
    {
      name: 'K2 community.html · 游客', page: 'community.html', role: null,
      checks: [
        { label: '三个内容流Tab', fn: (d) => count(d, '#feedTabs button'), expect: 3 },
        { label: '分区筛选存在', fn: (d) => (d.getElementById('zoneFilter') ? 'yes' : 'no'), expect: 'yes' },
        { label: '公开内容流有卡片', fn: (d) => (count(d, '#feedList .post-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '游客无发帖按钮', fn: (d) => (d.getElementById('btnCreatePost').hidden ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'K3 community.html · USER', page: 'community.html', role: 'USER',
      checks: [
        { label: '发帖按钮可触发', fn: (d) => (d.getElementById('btnCreatePost').hidden ? 'no' : 'yes'), expect: 'yes' },
        { label: '一键转分享入口存在', fn: (d) => (d.getElementById('btnFromOutfit') ? 'yes' : 'no'), expect: 'yes' },
        { label: '我的帖子管理可见', fn: (d) => (d.getElementById('myPostPanel').hidden ? 'no' : 'yes'), expect: 'yes' },
        { label: '我的帖子已回填', fn: (d) => (count(d, '#myPostList .my-post') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'K4 post.html · 游客详情', page: 'post.html?id=' + postId, role: null,
      checks: [
        { label: '标题已回填', fn: (d) => (text(d, 'postTitle').length > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '拆解单品卡存在', fn: (d) => (count(d, '#productList .product-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '单品卡跳商品详情', fn: (d) => (count(d, '#productList a[href^="/product.html?id="]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '点赞按钮存在', fn: (d) => (d.getElementById('likeBtn') ? 'yes' : 'no'), expect: 'yes' },
        { label: '评论输入框存在', fn: (d) => (d.getElementById('commentInput') ? 'yes' : 'no'), expect: 'yes' },
        { label: '举报按钮存在', fn: (d) => (d.getElementById('btnReport') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'K5 post.html · USER 点赞', page: 'post.html?id=' + postId, role: 'USER2',
      act: async (d) => { d.getElementById('likeBtn').click(); },
      checks: [
        { label: '点赞按钮可切换', fn: (d) => (d.getElementById('likeBtn').dataset.liked === 'true' ? 'yes' : 'no'), expect: 'yes' },
        { label: '点赞计数已回填', fn: (d) => (text(d, 'likeCount').indexOf('人点赞') >= 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '收同款按钮存在', fn: (d) => (count(d, '[data-save-product]') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'K6 profile.html · 我的发帖Tab', page: 'profile.html', role: 'USER',
      act: async (d) => { const b = d.querySelector('[data-panel="posts"]'); if (b) b.click(); },
      checks: [
        { label: '我的发帖页签存在', fn: (d) => (d.querySelector('[data-panel="posts"]') ? 'yes' : 'no'), expect: 'yes' },
        { label: '我的发帖列表已回填', fn: (d) => (count(d, '#myCommunityList .my-post-row') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '审核状态已展示', fn: (d) => ((d.getElementById('myCommunityList').textContent || '').indexOf('已通过') >= 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '帖子标题已回填', fn: (d) => ((d.getElementById('myCommunityList').textContent || '').indexOf(title) >= 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    }
  ];
}

/** 第四批：准备一个持有 CREATOR 徽章的内容作者（默认门槛 3 篇过审帖） */
async function ensureCreator() {
  const uname = 'qa_m_' + String(Date.now()).slice(-9);
  await fetch(BASE + '/api/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: uname, password: '123456', nickname: 'QA 种草姬' })
  });
  const cookie = await token(uname);
  let postId = null;
  for (let i = 1; i <= 3; i++) {
    const res = await fetch(BASE + '/api/community/posts', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: cookie },
      body: JSON.stringify({ title: 'QA_M_UI_' + uname + '_' + i, content: 'qa m ui body', postType: 'DISCUSS', zoneId: 1 })
    });
    const j = await res.json();
    if (!j || j.code !== 0) throw new Error('ensureCreator post failed: ' + JSON.stringify(j));
    postId = j.data.id;
  }
  const badges = await (await fetch(BASE + '/api/badges/mine', { headers: { Cookie: cookie } })).json();
  if (!badges || !badges.data || !badges.data.earned.some((b) => b.code === 'CREATOR')) {
    throw new Error('ensureCreator badge missing: ' + JSON.stringify(badges && badges.data && badges.data.earned));
  }
  return { cookie, postId };
}

/** N 组：商品图册 —— 准备：给 product 1 上传两张图（商家身份），供详情页渲染缩略图条 */
async function ensureGallery(merchantCookie) {
  const png = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
    'base64');
  for (let i = 0; i < 2; i++) {
    const fd = new FormData();
    fd.append('file', new Blob([png], { type: 'image/png' }), 'gallery' + i + '.png');
    const res = await fetch(BASE + '/api/merchant/products/1/images', {
      method: 'POST',
      headers: { Cookie: merchantCookie },
      body: fd
    });
    const j = await res.json();
    if (!j || j.code !== 0) throw new Error('ensureGallery failed: ' + JSON.stringify(j));
  }
}

/** N 组：商品图册断言（主图 + 缩略图条 + 切换） */
function nCases() {
  return [
    {
      name: 'N1 product.html?id=1 · 商品图册（主图 + 缩略图切换）',
      page: 'product.html?id=1', role: 'USER',
      act: async (d) => {
        const main = d.getElementById('pdMainImgEl');
        const thumbs = d.querySelectorAll('#pdThumbs .pd-thumb');
        if (main && thumbs.length > 1) {
          d.__mainBefore = main.getAttribute('src');
          thumbs[1].click();
        }
      },
      checks: [
        { label: '主图元素存在', fn: (d) => (d.getElementById('pdMainImgEl') ? 'yes' : 'no'), expect: 'yes' },
        { label: '缩略图条存在且不少于2张', fn: (d) => (count(d, '#pdThumbs .pd-thumb') >= 2 ? 'yes' : 'no'), expect: 'yes' },
        { label: '点击缩略图切换主图', fn: (d) => (d.__mainBefore && d.getElementById('pdMainImgEl').getAttribute('src') !== d.__mainBefore ? 'yes' : 'no'), expect: 'yes' },
        { label: '缩略图带选中标记', fn: (d) => (count(d, '#pdThumbs .pd-thumb[aria-selected="true"]') >= 1 ? 'yes' : 'no'), expect: 'yes' }
      ]
    }
  ];
}

/** 第四批 M 组：纯逛纪律 / 两产线分流 / 种草姬展示 / admin 新面板 */
function mCases(creator) {
  return [
    {
      name: 'M1 browse.html · 游客完整浏览', page: 'browse.html', role: null,
      checks: [
        { label: '四类内容区块存在', fn: (d) => ['browseZones', 'browseRanking', 'browseFeed', 'browseChallenges'].every((id) => d.getElementById(id)) ? 'yes' : 'no', expect: 'yes' },
        { label: '无转化焦虑信息', fn: (d) => (/[¥￥]|价格|促销|满减|优惠倒计时|库存紧张/.test(d.body.textContent || '') ? 'yes' : 'no'), expect: 'no' },
        { label: '分区美图已回填', fn: (d) => (count(d, '#browseZones .browse-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '排行榜已回填', fn: (d) => (count(d, '#browseRanking .rank-row') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '种草流已回填', fn: (d) => (count(d, '#browseFeed .browse-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '挑战展示已回填', fn: (d) => (count(d, '#browseChallenges .challenge-item') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '单品卡跳商品详情', fn: (d) => (count(d, '#browseZones a[href^="/product.html?id="]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '帖子卡跳帖子详情', fn: (d) => (count(d, '#browseFeed a[href^="/post.html?id="]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '投票入口存在', fn: (d) => (d.getElementById('browseVote') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'M2 browse.html · 游客互动引导登录', page: 'browse.html', role: null,
      act: async (d) => { const b = d.querySelector('[data-browse-like]'); if (b) b.click(); await sleep(900); },
      checks: [
        { label: '收藏按钮存在', fn: (d) => (count(d, '[data-browse-save]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '喜欢按钮可触发', fn: (d) => (count(d, '[data-browse-like]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '40100 登录引导文案', fn: (d) => (toastText(d).indexOf('请先登录') >= 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'M3 index.html · 双入口分流卡', page: 'index.html', role: null,
      checks: [
        { label: '分流卡存在', fn: (d) => (d.getElementById('laneEfficiency') && d.getElementById('laneBrowse') ? 'yes' : 'no'), expect: 'yes' },
        { label: '效率线滚动到目录', fn: (d) => (d.getElementById('laneEfficiencyCta') || {}).getAttribute ? d.getElementById('laneEfficiencyCta').getAttribute('href') : '', expect: '#catalog' },
        { label: '效率线尺码推荐入口', fn: (d) => (d.getElementById('laneSizeRecommend') ? 'yes' : 'no'), expect: 'yes' },
        { label: '娱乐线跳纯逛页', fn: (d) => (d.getElementById('laneBrowseCta') || {}).getAttribute ? d.getElementById('laneBrowseCta').getAttribute('href') : '', expect: '/browse.html' },
        { label: '既有钩子仍在', fn: (d) => ['heroWardrobe', 'catGroup', 'filterBar', 'grid', 'statProducts'].every((id) => d.getElementById(id)) ? 'yes' : 'no', expect: 'yes' }
      ]
    },
    {
      name: 'M4 index.html · USER 导航两产线分组', page: 'index.html', role: 'USER',
      checks: [
        { label: '效率组锚点仍在', fn: (d) => count(d, '.nav-efficiency a'), expect: 4 },
        { label: '效率组文案=个人中心', fn: (d) => Array.from(d.querySelectorAll('.nav-efficiency a')).map((a) => a.textContent.trim()).join('|'), expect: '逛商品|衣帽间|我的订单|个人中心' },
        { label: '娱乐组五项常驻', fn: (d) => count(d, '.nav-fun-links a'), expect: 5 },
        { label: '纯逛入口常驻导航', fn: (d) => (d.getElementById('navBrowse') || {}).getAttribute ? d.getElementById('navBrowse').getAttribute('href') : '', expect: '/browse.html' },
        { label: '角标逻辑保留', fn: (d) => (d.getElementById('cartBadge') && d.getElementById('wishBadge') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'M5 community.html · 种草姬标识', page: 'community.html', role: 'M',
      checks: [
        { label: '内容流作者徽章展示', fn: (d) => (count(d, '#feedList [data-badge-code="CREATOR"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '徽章文案正确', fn: (d) => (text(d, 'feedList').indexOf('种草姬') >= 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'M6 post.html · 种草姬标识', page: 'post.html?id=' + creator.postId, role: 'M',
      checks: [
        { label: '详情作者徽章展示', fn: (d) => (count(d, '#postMeta [data-badge-code="CREATOR"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '详情作者名已回填', fn: (d) => (text(d, 'postMeta').length > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'M7 profile.html · 徽章墙自动包含', page: 'profile.html', role: 'M',
      act: async (d) => { const b = d.querySelector('[data-panel="badges"]'); if (b) b.click(); await sleep(700); },
      checks: [
        { label: '徽章墙含 CREATOR', fn: (d) => (count(d, '#badgeWall [data-badge-code="CREATOR"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '图鉴含 CREATOR', fn: (d) => (count(d, '#badgeCatalog [data-catalog-code="CREATOR"]') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'M8 admin.html · 新增运营治理面板', page: 'admin.html', role: 'ADMIN',
      act: async (d) => { const b = d.querySelector('#sideNavExtra [data-panel="communityAudit"]'); if (b) b.click(); await sleep(900); },
      checks: [
        { label: '既有侧栏仍为7项', fn: (d) => count(d, '#sideNav button'), expect: 7 },
        { label: '新增分组三项', fn: (d) => count(d, '#sideNavExtra button'), expect: 3 },
        { label: '三个新面板存在', fn: (d) => ['panel-communityAudit', 'panel-communityReports', 'panel-challengeAdmin'].every((id) => d.getElementById(id)) ? 'yes' : 'no', expect: 'yes' },
        { label: '社区审核面板可触发', fn: (d) => (text(d, 'panel-communityAudit').indexOf('社区内容审核') >= 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '既有审核面板保留', fn: (d) => (d.getElementById('panel-products') && d.getElementById('panel-merchant') ? 'yes' : 'no'), expect: 'yes' }
      ]
    }
  ];
}

/** 玩法层 UI 前置：准备一条榜单记录与一个已结束的挑战赛事榜 */
async function ensurePlay(cookies) {
  await fetch(BASE + '/api/scores/outfits/1', { method: 'POST', headers: { Cookie: cookies.USER } });
  const res = await fetch(BASE + '/api/admin/challenges', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: cookies.ADMIN },
    body: JSON.stringify({
      title: 'QA_UI_Play_' + String(Date.now()).slice(-8), rule: 'r', description: 'd',
      attrRequirements: '{"threshold":1}', badgeCode: 'CHALLENGE_MINIMAL',
      difficulty: 'EASY', status: 'ONGOING'
    })
  });
  const ch = await res.json();
  if (!ch || ch.code !== 0) throw new Error('ensurePlay challenge failed: ' + JSON.stringify(ch));
  const cid = ch.data.id;
  await fetch(BASE + '/api/challenges/' + cid + '/attempts', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: cookies.USER },
    body: JSON.stringify({ clothingIds: [1, 2, 3, 4] })
  });
  await fetch(BASE + '/api/admin/challenges/' + cid + '/status', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: cookies.ADMIN },
    body: JSON.stringify({ status: 'ENDED' })
  });
  return { challengeId: cid };
}

/** 玩法层 L 组：只查元素存在/可触发/回填，不查 CSS/视觉 */
function playCases(challengeId) {
  return [
    {
      name: 'L1 ranking.html · 游客', page: 'ranking.html', role: null,
      act: async (d) => { const row = d.querySelector('#rankingList .rk-row'); if (row) row.click(); await sleep(1200); },
      checks: [
        { label: '排行榜已渲染', fn: (d) => (count(d, '#rankingList .rk-row') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '分区筛选存在', fn: (d) => (count(d, '#rankingZone option') >= 5 ? 'yes' : 'no'), expect: 'yes' },
        { label: '周榜按钮可触发', fn: (d) => (d.querySelector('[data-period="weekly"]') ? 'yes' : 'no'), expect: 'yes' },
        { label: '榜单行可展开LOOK详情', fn: (d) => (count(d, '#rankingList .rk-detail-row') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '详情含拆解单品跳转', fn: (d) => (count(d, '#rankingList .rk-detail-items a[href^="/product.html?id="]') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L2 challenge.html · 游客', page: 'challenge.html', role: null,
      checks: [
        { label: '挑战列表已渲染', fn: (d) => (count(d, '#challengeList .ch-card') >= 3 ? 'yes' : 'no'), expect: 'yes' },
        { label: '状态筛选按钮存在', fn: (d) => (count(d, '#challengeFilters button') >= 3 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L3 challenge.html?id=1 · USER', page: 'challenge.html?id=1', role: 'USER',
      checks: [
        { label: '挑战标题已回填', fn: (d) => (text(d, 'challengeTitle').length > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '可选衣物已渲染', fn: (d) => (count(d, '#challengeItems .chPick') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '提交按钮存在', fn: (d) => (d.getElementById('btnSubmitAttempt') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L4 challenge.html?id=1 · 闯关可触发', page: 'challenge.html?id=1', role: 'USER',
      act: async (d) => {
        const picks = d.querySelectorAll('#challengeItems .chPick');
        if (picks[0]) picks[0].click();
        if (picks[1]) picks[1].click();
        d.getElementById('btnSubmitAttempt').click();
      },
      checks: [
        { label: '本次分数已回填', fn: (d) => ((d.getElementById('attemptResult').textContent || '').indexOf('分') >= 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L5 challenge.html · 赛事榜', page: 'challenge.html?id=' + challengeId, role: 'USER',
      checks: [
        { label: '赛事榜已渲染', fn: (d) => (count(d, '#leaderboard .ch-row') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L6 profile.html · 徽章墙', page: 'profile.html', role: 'USER',
      act: async (d) => { const b = d.querySelector('[data-panel="badges"]'); if (b) b.click(); },
      checks: [
        { label: '徽章墙Tab存在', fn: (d) => (d.querySelector('[data-panel="badges"]') ? 'yes' : 'no'), expect: 'yes' },
        { label: '已获徽章可渲染', fn: (d) => (count(d, '#badgeWall .ch-badge') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '全量图鉴已渲染', fn: (d) => (count(d, '#badgeCatalog [data-catalog-code]') >= 9 ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L7 wardrobe.html · 搭配打分', page: 'wardrobe.html', role: 'USER',
      act: async (d) => { const b = d.querySelector('.outfit-row [data-op="score"]'); if (b) b.click(); },
      checks: [
        { label: '去打分入口存在', fn: (d) => (count(d, '.outfit-row [data-op="score"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
        { label: '打分结果弹窗可触发', fn: (d) => (d.getElementById('mScoreOk') ? 'yes' : 'no'), expect: 'yes' }
      ]
    },
    {
      name: 'L8 product.html?id=1 · 上榜穿搭', page: 'product.html?id=1', role: 'USER',
      checks: [
        { label: '上榜穿搭模块存在', fn: (d) => (d.getElementById('rankedOutfits') ? 'yes' : 'no'), expect: 'yes' },
        { label: '上榜穿搭已回填', fn: (d) => (count(d, '#rankedOutfitList .review-item') > 0 ? 'yes' : 'no'), expect: 'yes' }
      ]
    }
  ];
}

/* ---------------- 用例定义 ---------------- */
const CASES = [
  /* ===== 公开页 · 四角色导航 ===== */
  {
    name: 'H1 index.html · 游客',
    page: 'index.html', role: null,
    checks: [
      { label: '导航角色=GUEST', fn: navRole, expect: 'GUEST' },
      { label: '导航项=1（逛商品）', fn: navLinks, expect: 1 },
      { label: '导航文案=逛商品', fn: navLabels, expect: '逛商品' },
      { label: '无消费者入口', fn: consumerLinks, expect: 0 },
      { label: '无购物车角标', fn: hasCartBadge, expect: 'no' },
      { label: '商品卡片>0', fn: (d) => (count(d, '.product-card') > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H2 index.html · USER',
    page: 'index.html', role: 'USER',
    checks: [
      { label: '导航角色=USER', fn: navRole, expect: 'USER' },
      { label: '导航项=4', fn: navLinks, expect: 4 },
      { label: '导航文案=逛商品|衣帽间|我的订单|个人中心', fn: navLabels, expect: '逛商品|衣帽间|我的订单|个人中心' },
      { label: '购物车角标存在', fn: hasCartBadge, expect: 'yes' }
    ]
  },
  {
    name: 'H3 index.html · MERCHANT（只读）',
    page: 'index.html', role: 'MERCHANT',
    checks: [
      { label: '导航角色=MERCHANT', fn: navRole, expect: 'MERCHANT' },
      { label: '导航项=1（GAP-1：B 端不带逛商品）', fn: navLabels, expect: '商家中心' },
      { label: '无消费者入口', fn: consumerLinks, expect: 0 },
      { label: '无购物车角标', fn: hasCartBadge, expect: 'no' },
      { label: '商品卡片>0（内容可看）', fn: (d) => (count(d, '.product-card') > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H4 index.html · ADMIN（只读）',
    page: 'index.html', role: 'ADMIN',
    checks: [
      { label: '导航角色=ADMIN', fn: navRole, expect: 'ADMIN' },
      { label: '导航项=1（GAP-1：B 端不带逛商品）', fn: navLabels, expect: '管理后台' },
      { label: '无消费者入口', fn: consumerLinks, expect: 0 },
      { label: '无购物车角标', fn: hasCartBadge, expect: 'no' }
    ]
  },

  /* ===== URL 直访拦截：消费者页面 ===== */
  {
    name: 'H5 wardrobe.html · MERCHANT（守卫拦截）',
    page: 'wardrobe.html', role: 'MERCHANT',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '衣物未渲染', fn: (d) => count(d, '#itemGrid .wb-card'), expect: 0 },
      { label: '未调用业务接口（统计文案仍为加载中）', fn: (d) => (text(d, 'wbMeta').indexOf('件衣物') >= 0 ? 'loaded' : 'not-loaded'), expect: 'not-loaded' }
    ]
  },
  {
    name: 'H6 wardrobe.html · ADMIN（守卫拦截）',
    page: 'wardrobe.html', role: 'ADMIN',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '衣物未渲染', fn: (d) => count(d, '#itemGrid .wb-card'), expect: 0 }
    ]
  },
  {
    name: 'H7 wardrobe.html · 游客（守卫拦截）',
    page: 'wardrobe.html', role: null,
    checks: [
      { label: '提示先登录', fn: (d) => (toastText(d).indexOf('请先登录') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '衣物未渲染', fn: (d) => count(d, '#itemGrid .wb-card'), expect: 0 }
    ]
  },
  {
    name: 'H8 orders.html · MERCHANT（守卫拦截）',
    page: 'orders.html', role: 'MERCHANT',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '订单未渲染', fn: (d) => count(d, '#orders .order-card'), expect: 0 }
    ]
  },
  {
    name: 'H9 orders.html · ADMIN（守卫拦截）',
    page: 'orders.html', role: 'ADMIN',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '订单未渲染', fn: (d) => count(d, '#orders .order-card'), expect: 0 }
    ]
  },
  {
    name: 'H10 orders.html · 游客（守卫拦截）',
    page: 'orders.html', role: null,
    checks: [
      { label: '提示先登录', fn: (d) => (toastText(d).indexOf('请先登录') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '订单未渲染', fn: (d) => count(d, '#orders .order-card'), expect: 0 }
    ]
  },
  {
    name: 'H11 cart.html · MERCHANT（守卫拦截）',
    page: 'cart.html', role: 'MERCHANT',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '购物车行未渲染', fn: (d) => count(d, '.cart-row'), expect: 0 }
    ]
  },
  {
    name: 'H12 cart.html · ADMIN（守卫拦截）',
    page: 'cart.html', role: 'ADMIN',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '购物车行未渲染', fn: (d) => count(d, '.cart-row'), expect: 0 }
    ]
  },
  {
    name: 'H13 profile.html · MERCHANT（守卫拦截）',
    page: 'profile.html', role: 'MERCHANT',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '入驻表单未渲染（#apShopName 不存在）', fn: (d) => (d.getElementById('apShopName') ? 'yes' : 'no'), expect: 'no' },
      { label: '入驻状态组件不在 profile 页', fn: (d) => (d.getElementById('applyStatusTag') ? 'yes' : 'no'), expect: 'no' },
      { label: '入驻主体组件不在 profile 页', fn: (d) => (d.getElementById('applyBody') ? 'yes' : 'no'), expect: 'no' }
    ]
  },
  {
    name: 'H14 merchant.html · USER（守卫拦截）',
    page: 'merchant.html', role: 'USER',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '概览数字未渲染', fn: (d) => count(d, '#panel-overview .stat-box'), expect: 0 }
    ]
  },
  {
    name: 'H15 admin.html · MERCHANT（守卫拦截）',
    page: 'admin.html', role: 'MERCHANT',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H16 admin.html · USER（守卫拦截）',
    page: 'admin.html', role: 'USER',
    checks: [
      { label: '提示无权访问', fn: (d) => (toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '平台数字未渲染', fn: (d) => count(d, '#panel-overview .stat'), expect: 0 }
    ]
  },

  /* ===== 业务页 · 正常角色 ===== */
  {
    name: 'H17 wardrobe.html · USER（三分区）',
    page: 'wardrobe.html', role: 'USER',
    checks: [
      { label: '四个 Tab（含衣橱洞察）', fn: (d) => count(d, '#wbTabs button'), expect: 4 },
      { label: '衣物卡片>0', fn: (d) => (count(d, '#itemGrid .wb-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '无图衣物色块占位>0', fn: (d) => (count(d, '#itemGrid .item-swatch') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '统计文案含"件衣物"', fn: (d) => (text(d, 'wbMeta').indexOf('件衣物') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '「今天穿什么」按钮', fn: (d) => (d.getElementById('btnToday') ? 'yes' : 'no'), expect: 'yes' },
      { label: '品类筛选 chip=8', fn: (d) => count(d, '#fCategory .chip'), expect: 8 }
    ]
  },
  {
    name: 'H18 wardrobe.html · USER（搭配/补齐 tab）',
    page: 'wardrobe.html', role: 'USER',
    act: async (d) => {
      d.querySelector('#wbTabs [data-tab="outfits"]').click();
      await sleep(700);
      d.querySelector('#wbTabs [data-tab="fill"]').click();
    },
    checks: [
      { label: '四区画布 4 格', fn: (d) => count(d, '#canvasGrid .zone-card'), expect: 4 },
      { label: '已保存搭配>0', fn: (d) => (count(d, '#outfitList .outfit-row') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '补齐候选>0', fn: (d) => (count(d, '#fillList .picker-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '补齐卡带「去商城」', fn: (d) => (Array.from(d.querySelectorAll('#fillList a')).some((a) => a.textContent.indexOf('去商城') >= 0) ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H19 orders.html · USER（买家视角）',
    page: 'orders.html', role: 'USER',
    checks: [
      { label: '订单卡片>0', fn: (d) => (count(d, '.order-card') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '可见物流信息', fn: (d) => ((d.body.textContent || '').indexOf('物流：') >= 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H20 cart.html · USER',
    page: 'cart.html', role: 'USER',
    checks: [
      { label: '结算按钮存在', fn: (d) => (d.getElementById('btnSubmit') ? 'yes' : 'no'), expect: 'yes' },
      { label: '合计金额已渲染', fn: (d) => (text(d, 'sumTotal').indexOf('¥') === 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H21 profile.html · USER（档案区块）',
    page: 'profile.html', role: 'USER',
    checks: [
      { label: '档案区块已渲染', fn: (d) => (text(d, 'completeTag').length > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H21b merchant-apply.html · USER（入驻卡片）',
    page: 'merchant-apply.html', role: 'USER',
    checks: [
      { label: '入驻主体存在', fn: (d) => (d.getElementById('applyBody') ? 'yes' : 'no'), expect: 'yes' },
      { label: '入驻状态已渲染', fn: (d) => (text(d, 'applyStatusTag').length > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '入驻表单存在', fn: (d) => (d.getElementById('apShopName') ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H22 merchant.html · MERCHANT（工作台）',
    page: 'merchant.html', role: 'MERCHANT',
    checks: [
      { label: '工作台导航标记', fn: (d) => (d.querySelector('.nav-links[data-workbench]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '工作台导航无消费者链接', fn: navLinks, expect: 0 },
      { label: '无购物车角标', fn: hasCartBadge, expect: 'no' },
      { label: '6 个面板入口（含退款处理）', fn: (d) => count(d, '#sideNav button'), expect: 6 },
      { label: '概览 4 个数字块', fn: (d) => count(d, '#panel-overview .stat-box'), expect: 4 },
      { label: '概览数字非空', fn: (d) => truthyText(d, '#panel-overview .stat-box b'), expect: 'yes' },
      { label: '待发货角标存在', fn: (d) => (d.getElementById('shipBadge') ? 'yes' : 'no'), expect: 'yes' },
      { label: '库存预警区块有内容', fn: (d) => (text(d, 'stockWarnBox').length > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H23 merchant.html · MERCHANT（订单/商品面板）',
    page: 'merchant.html', role: 'MERCHANT',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="orders"]').click();
      await sleep(1100);
    },
    checks: [
      { label: '订单状态 chips=4', fn: (d) => count(d, '#panel-orders [data-status]'), expect: 4 },
      { label: '待发货 chip 存在', fn: (d) => (d.querySelector('#panel-orders [data-status="PENDING_SHIPMENT"]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '订单卡片>0', fn: (d) => (count(d, '#panel-orders .card-pad') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '发货按钮存在', fn: (d) => (count(d, '#panel-orders [data-ship]') > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H24 merchant.html · MERCHANT（商品面板）',
    page: 'merchant.html', role: 'MERCHANT',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="products"]').click();
      await sleep(1300);
      const t = d.querySelector('#panel-products [data-sku-toggle]');
      if (t) t.click();
    },
    checks: [
      { label: '商品表格有行', fn: (d) => (count(d, '#panel-products tbody tr') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '含库存列', fn: (d) => ((d.getElementById('panel-products') || {}).textContent.indexOf('库存') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: 'SKU 明细可展开', fn: (d) => (count(d, '#panel-products [data-sku-row]:not([hidden])') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '行内改价/改库存输入框', fn: (d) => (count(d, '#panel-products [data-f]') > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H25 admin.html · ADMIN（工作台）',
    page: 'admin.html', role: 'ADMIN',
    checks: [
      { label: '工作台导航标记', fn: (d) => (d.querySelector('.nav-links[data-workbench]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '无消费者链接', fn: navLinks, expect: 0 },
      { label: '无购物车角标', fn: hasCartBadge, expect: 'no' },
      { label: '7 个面板入口', fn: (d) => count(d, '#sideNav button'), expect: 7 },
      { label: '概览数字块 8 个', fn: (d) => count(d, '#panel-overview .stat-box'), expect: 8 },
      { label: '概览数字非空', fn: (d) => truthyText(d, '#panel-overview .stat-box b'), expect: 'yes' }
    ]
  },
  {
    name: 'H26 admin.html · ADMIN（商家管理/用户管理）',
    page: 'admin.html', role: 'ADMIN',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="merchant"]').click();
      await sleep(1300);
    },
    checks: [
      { label: '「入驻审核」区块', fn: (d) => ((d.getElementById('panel-merchant') || {}).textContent.indexOf('入驻审核') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '「商家列表」区块', fn: (d) => ((d.getElementById('panel-merchant') || {}).textContent.indexOf('商家列表') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '商家表格有行', fn: (d) => (count(d, '#panel-merchant .table tbody tr') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '含店铺资料列（只读）', fn: (d) => ((d.getElementById('panel-merchant') || {}).textContent.indexOf('店铺资料') >= 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },

  /* ===== 通知中心 H27+ ===== */
  {
    name: 'H27 notifications.html · USER（三分类与列表）',
    page: 'notifications.html', role: 'USER',
    checks: [
      { label: '铃铛入口存在', fn: (d) => (d.getElementById('btnNotif') ? 'yes' : 'no'), expect: 'yes' },
      { label: '分类 Tab=4（全部/交易/审核/系统）', fn: (d) => count(d, '#notifTabs .chip'), expect: 4 },
      { label: '列表项>0', fn: (d) => (count(d, '#notifList .notif-item') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '未读项有 unread 标记', fn: (d) => (count(d, '#notifList .notif-item.unread') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '全部已读按钮存在', fn: (d) => (d.getElementById('btnReadAll') ? 'yes' : 'no'), expect: 'yes' },
      { label: '角标数字已渲染或隐藏', fn: (d) => {
        const b = d.getElementById('notifBadge');
        return b ? ((b.textContent || '').trim().length > 0 || b.hidden ? 'yes' : 'no') : 'no';
      }, expect: 'yes' }
    ]
  },
  {
    name: 'H28 notifications.html · USER（交易分类筛选）',
    page: 'notifications.html', role: 'USER',
    act: async (d) => {
      const tab = d.querySelector('#notifTabs [data-cat="TRADE"]');
      if (tab) tab.click();
      await sleep(900);
    },
    checks: [
      { label: '交易 Tab 选中', fn: (d) => (d.querySelector('#notifTabs [data-cat="TRADE"].on') ? 'yes' : 'no'), expect: 'yes' },
      { label: '交易列表>0', fn: (d) => (count(d, '#notifList .notif-item') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '列表项带时间文案', fn: (d) => truthyText(d, '#notifList .notif-time'), expect: 'yes' }
    ]
  },
  {
    // 用 user2 而非 user1：本用例会真实点「全部已读」把未读清零；
    // 若用 user1 会破坏 H27「未读项有 unread 标记」的前置数据，导致下一轮回归必挂。
    name: 'H29 notifications.html · USER2（全部已读）',
    page: 'notifications.html', role: 'USER2',
    act: async (d) => {
      const btn = d.getElementById('btnReadAll');
      if (btn) btn.click();
      await sleep(400);
      const ok = d.getElementById('mOk');
      if (ok) ok.click();
      await sleep(900);
    },
    checks: [
      { label: '全部已读后无 unread 项', fn: (d) => count(d, '#notifList .notif-item.unread'), expect: 0 },
      { label: '角标已隐藏', fn: (d) => {
        const b = d.getElementById('notifBadge');
        return !b || b.hidden ? 'yes' : 'no';
      }, expect: 'yes' }
    ]
  },
  {
    name: 'H30 notifications.html · 游客（守卫拦截）',
    page: 'notifications.html', role: null,
    checks: [
      { label: '提示先登录', fn: (d) => (toastText(d).indexOf('请先登录') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '通知列表未渲染', fn: (d) => count(d, '#notifList .notif-item'), expect: 0 },
      { label: '无铃铛入口', fn: (d) => (d.getElementById('btnNotif') ? 'yes' : 'no'), expect: 'no' }
    ]
  },

  /* ===== 商品详情页增强 H31+ ===== */
  {
    name: 'H31 product.html?id=1 · USER（评价区与相似参考）',
    page: 'product.html?id=1', role: 'USER',
    checks: [
      { label: '评价区存在', fn: (d) => (d.getElementById('reviewSection') ? 'yes' : 'no'), expect: 'yes' },
      { label: '评价列表>0', fn: (d) => (count(d, '#reviewList .review-item') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '星级已渲染', fn: (d) => (count(d, '#reviewList .review-stars') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '排序 Tab=2', fn: (d) => count(d, '#reviewTabs .chip'), expect: 2 },
      { label: '写评价入口存在', fn: (d) => (d.getElementById('btnWriteReview') ? 'yes' : 'no'), expect: 'yes' },
      { label: 'D-1 已填档案态=READY', fn: (d) => (d.getElementById('recoBox') || {}).dataset ? d.getElementById('recoBox').dataset.guide : '', expect: 'READY' },
      { label: '样本不足时相似卡不渲染', fn: (d) => {
        const b = d.getElementById('similarBox');
        return !b || b.hidden ? 'yes' : 'no';
      }, expect: 'yes' },
      { label: '到货提醒容器存在', fn: (d) => (d.getElementById('restockBox') ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H32 product.html?id=1 · 游客（D-1 引导态 A）',
    page: 'product.html?id=1', role: null,
    checks: [
      { label: 'D-1 引导态=GUEST', fn: (d) => (d.getElementById('recoBox') || {}).dataset ? d.getElementById('recoBox').dataset.guide : '', expect: 'GUEST' },
      { label: '引导标题正确', fn: (d) => text(d, 'guideTitle'), expect: '想要更合身的推荐？' },
      { label: '引导含价值文案', fn: (d) => (text(d, 'guideContent').indexOf('填写身高体重') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '引导跳转登录', fn: (d) => {
        const a = d.getElementById('guideAction');
        return a && a.getAttribute('href').indexOf('/login.html?from=') === 0 ? 'yes' : 'no';
      }, expect: 'yes' },
      { label: '评价区游客可读', fn: (d) => (d.getElementById('reviewSection') ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H33 product.html?id=1 · USER2（D-1 引导态 B）',
    page: 'product.html?id=1', role: 'USER2',
    checks: [
      { label: 'D-1 引导态=PROFILE_MISSING', fn: (d) => (d.getElementById('recoBox') || {}).dataset ? d.getElementById('recoBox').dataset.guide : '', expect: 'PROFILE_MISSING' },
      { label: '引导标题正确', fn: (d) => text(d, 'guideTitle'), expect: '填个身材，推荐更准' },
      { label: '引导跳转档案页', fn: (d) => {
        const a = d.getElementById('guideAction');
        return a && a.getAttribute('href').indexOf('/profile.html?redirect=') === 0 ? 'yes' : 'no';
      }, expect: 'yes' }
    ]
  },

  /* ===== 本轮新功能：只断言元素存在、可触发、数据回填 ===== */
  {
    name: 'H34 orders.html · USER（退款入口与申请弹窗）',
    page: 'orders.html', role: 'USER',
    act: async (d) => {
      const b = d.querySelector('[data-act="refund"]');
      if (b) b.click();
      await sleep(500);
    },
    checks: [
      { label: '申请退款按钮存在', fn: (d) => (count(d, '[data-act="refund"]') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '退款申请弹窗可触发', fn: (d) => (d.getElementById('rfOk') ? 'yes' : 'no'), expect: 'yes' },
      { label: '退款类型可点选', fn: (d) => (count(d, '#rfType [data-type]') >= 2 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H35 profile.html · USER（地址簿与足迹 Tab）',
    page: 'profile.html', role: 'USER',
    act: async (d) => {
      const tab = d.querySelector('[data-panel="address"]');
      if (tab) tab.click();
      await sleep(600);
    },
    checks: [
      { label: '地址 Tab 存在', fn: (d) => (d.querySelector('[data-panel="address"]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '新增地址按钮存在', fn: (d) => (d.getElementById('btnAddAddr') ? 'yes' : 'no'), expect: 'yes' },
      { label: '地址区已渲染（列表或空态）', fn: (d) => (count(d, '#addrBox [data-addr-id], #addrBox [data-addr-add]') > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '浏览足迹 Tab 存在', fn: (d) => (d.querySelector('[data-panel="history"]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '清空足迹按钮存在', fn: (d) => (d.getElementById('btnClearHistory') ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H36 cart.html · USER（满减展示与地址下拉）',
    page: 'cart.html', role: 'USER',
    checks: [
      { label: '地址下拉存在', fn: (d) => (d.getElementById('addrSelect') ? 'yes' : 'no'), expect: 'yes' },
      { label: '优惠行存在', fn: (d) => (d.getElementById('discountRow') ? 'yes' : 'no'), expect: 'yes' },
      { label: '已省标签存在', fn: (d) => (d.getElementById('savedBadge') ? 'yes' : 'no'), expect: 'yes' },
      { label: '凑单提示已回填', fn: (d) => (text(d, 'tierHint').length > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H37 merchant.html · MERCHANT（退款/趋势/编辑入口）',
    page: 'merchant.html', role: 'MERCHANT',
    act: async (d) => {
      const tab = d.querySelector('#sideNav [data-panel="products"]');
      if (tab) tab.click();
      await sleep(700);
      const b = d.querySelector('[data-edit-product]');
      if (b) b.click();
      await sleep(600);
    },
    checks: [
      { label: '退款处理 Tab 存在', fn: (d) => (d.querySelector('[data-panel="refunds"]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '7/30 天趋势切换存在', fn: (d) => (d.querySelector('.segmented [data-days="7"]') && d.querySelector('.segmented [data-days="30"]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '趋势数据已回填', fn: (d) => (text(d, 'trendSummary').length > 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '商品编辑弹窗可触发', fn: (d) => (d.getElementById('peSave') ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H38 product.html?id=1 · USER（AI 造型师）',
    page: 'product.html?id=1', role: 'USER',
    act: async (d) => {
      const b = d.getElementById('btnStylist');
      if (b) b.click();
      await sleep(600);
    },
    checks: [
      { label: '造型师按钮存在', fn: (d) => (d.getElementById('btnStylist') ? 'yes' : 'no'), expect: 'yes' },
      { label: '推荐结果已回填', fn: (d) => (text(d, 'stylistBox').indexOf('整体协调分') >= 0 ? 'yes' : 'no'), expect: 'yes' },
      { label: '推荐项含商品链接', fn: (d) => (count(d, '[data-stylist-product]') > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  },
  {
    name: 'H39 wardrobe.html · USER（洞察/批量/今日穿搭）',
    page: 'wardrobe.html', role: 'USER',
    act: async (d) => {
      const b = d.getElementById('btnOtd');
      if (b) b.click();
      await sleep(700);
    },
    checks: [
      { label: '洞察 Tab 存在', fn: (d) => (d.querySelector('[data-tab="insights"]') ? 'yes' : 'no'), expect: 'yes' },
      { label: '批量操作条存在', fn: (d) => (d.getElementById('bulkBar') ? 'yes' : 'no'), expect: 'yes' },
      { label: '导入向导按钮存在', fn: (d) => (d.getElementById('btnImportWizard') ? 'yes' : 'no'), expect: 'yes' },
      { label: '今日穿搭结果可触发', fn: (d) => (text(d, 'otdResult').length > 0 ? 'yes' : 'no'), expect: 'yes' }
    ]
  }
];

(async () => {
  const cookies = {
    USER: await token('user1'),
    USER2: await token('user2'),
    MERCHANT: await token('merchant1'),
    ADMIN: await token('admin')
  };
  const voteData = await ensureVote();
  const community = await ensureCommunity();
  const play = await ensurePlay(cookies);
  const creator = await ensureCreator();
  cookies.M = creator.cookie;
  CASES.push(...extraCases(voteData.voteId));
  CASES.push(...communityCases(community.postId, community.title));
  CASES.push(...playCases(play.challengeId));
  CASES.push(...mCases(creator));
  await ensureGallery(cookies.MERCHANT);
  CASES.push(...nCases());

  let total = 0;
  let failed = 0;
  let errorPages = 0;
  const failLines = [];

  for (const c of CASES) {
    const { dom, errors } = await open(c.page, c.role ? cookies[c.role] : null, c.act);
    console.log('\n== ' + c.name + ' [' + c.page + ' · ' + (c.role || 'GUEST') + ']');
    for (const chk of c.checks) {
      let actual;
      try { actual = chk.fn(dom.window.document, dom.window); } catch (e) { actual = 'ERR:' + e.message; }
      const ok = String(actual) === String(chk.expect);
      total++;
      if (!ok) { failed++; failLines.push(c.name + ' / ' + chk.label + ' => got:' + actual + ' want:' + chk.expect); }
      console.log(`  ${ok ? 'PASS' : 'FAIL'}  ${chk.label} => ${actual}`);
    }
    // 每页必须零控制台错误 / 零未捕获异常
    total++;
    if (errors.length) {
      errorPages++;
      failed++;
      failLines.push(c.name + ' / 控制台错误=' + errors.length);
    }
    console.log(`  ${errors.length ? 'FAIL' : 'PASS'}  控制台错误数 => ${errors.length}`);
    errors.slice(0, 4).forEach((e) => console.log('     ' + e));
    dom.window.close();
  }

  console.log(`\n断言 ${total} 条，失败 ${failed} 条；含控制台错误页面 ${errorPages} 个`);
  if (failed) {
    console.log('---- 失败清单 ----');
    failLines.forEach((l) => console.log('  - ' + l));
  }
  process.exit(failed ? 1 : 0);
})();
