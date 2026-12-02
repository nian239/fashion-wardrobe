/* ============================================================
   前端页面校验（jsdom 真跑页面脚本）
   用法：
     NODE_PATH=E:/code/.toolchain/uicheck/node_modules node scripts/uicheck.js [baseUrl]
   校验内容：按角色渲染导航、页面守卫生效、控制台无报错、关键区块有内容
   ============================================================ */
const { JSDOM, VirtualConsole } = require('jsdom');

const BASE = process.argv[2] || 'http://127.0.0.1:8080';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** 登录拿 fashion_token，拼成 Cookie 头 */
async function token(username, password) {  const res = await fetch(BASE + '/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password })
  });
  const body = await res.json();
  if (!body || body.code !== 0) throw new Error('login failed: ' + username);
  const raw = typeof res.headers.getSetCookie === 'function'
    ? res.headers.getSetCookie()
    : [res.headers.get('set-cookie') || ''];
  const hit = raw.find((c) => c && c.indexOf('fashion_token=') === 0);
  if (!hit) throw new Error('no token cookie for ' + username);
  return hit.split(';')[0];
}

/** 带 Cookie 的接口调用（用于准备测试数据） */
async function api(cookie, path, init) {
  const opts = Object.assign({}, init || {});
  opts.headers = Object.assign({ 'Content-Type': 'application/json' }, opts.headers || {}, { Cookie: cookie });
  const res = await fetch(BASE + path, opts);
  return res.json();
}

/**
 * 造一张「待发货」订单：让商家端「发货」按钮的断言有真实数据可测。
 * @returns {Promise<number|null>} 订单 ID（未推进到待发货时返回 null）
 */
async function prepareShippableOrder(cookie) {
  const p = await api(cookie, '/api/products/1');
  const skuId = p.data.skus[0].id;
  await api(cookie, '/api/cart', { method: 'POST', body: JSON.stringify({ skuId, quantity: 1 }) });
  const o = await api(cookie, '/api/orders', {
    method: 'POST',
    body: JSON.stringify({ receiverName: 'UI检查', receiverPhone: '13800000009', receiverAddress: '深圳市南山区科技园' })
  });
  const oid = o.data[0].id;
  await api(cookie, '/api/orders/' + oid + '/pay', { method: 'POST' });
  for (let i = 0; i < 20; i++) {
    const cur = await api(cookie, '/api/orders/' + oid);
    if (cur.data && cur.data.status === 'PENDING_SHIPMENT') return oid;
    await sleep(1000);
  }
  return null;
}

async function run(c, cookie) {
  const errors = [];
  const html = await (await fetch(BASE + '/' + c.page.split('?')[0])).text();
  const vc = new VirtualConsole();
  vc.on('jsdomError', (e) => {
    if (!/Not implemented/.test(String(e && e.message))) errors.push('[jsdomError] ' + e.message);
  });

  const dom = new JSDOM(html, {
    url: BASE + '/' + c.page,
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

  await sleep(2600);
  if (c.act) {
    await c.act(dom.window.document);
    await sleep(1600);
  }

  const results = (c.checks || []).map((chk) => {
    let actual;
    try { actual = chk.fn(dom.window.document, dom.window); } catch (e) { actual = 'ERR:' + e.message; }
    return { label: chk.label, actual, ok: String(actual) === String(chk.expect) };
  });
  return { results, errors };
}

/* ---------------- 断言工具 ---------------- */
const navLinks = (d) => d.querySelectorAll('.nav-links a').length;
const navRole = (d) => (d.getElementById('nav') || {}).dataset ? d.getElementById('nav').dataset.role : '';
const hasText = (d, t) => (d.body.textContent || '').indexOf(t) >= 0 ? 'yes' : 'no';
const toastText = (d) => {
  const el = d.getElementById('toast');
  return el ? (el.textContent || '').trim() : '';
};

const CASES = [
  /* ---------- 游客 ---------- */
  {
    name: 'index.html · 游客',
    page: 'index.html',
    role: null,
    checks: [
      { label: '导航角色=GUEST', fn: navRole, expect: 'GUEST' },
      { label: '游客导航仅 1 项（逛商品）', fn: navLinks, expect: 1 },
      { label: '无衣帽间入口', fn: (d) => d.querySelector('.nav-links a[href="/wardrobe.html"]') ? 'yes' : 'no', expect: 'no' },
      { label: '无购物车角标', fn: (d) => d.getElementById('cartBadge') ? 'yes' : 'no', expect: 'no' },
      { label: '商品卡片 > 0', fn: (d) => d.querySelectorAll('.product-card').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: 'hero 衣帽间按钮已隐藏', fn: (d) => d.getElementById('heroWardrobe').style.display, expect: 'none' }
    ]
  },
  /* ---------- 普通用户 ---------- */
  {
    name: 'index.html · USER',
    page: 'index.html',
    role: 'USER',
    checks: [
      { label: '导航角色=USER', fn: navRole, expect: 'USER' },
      { label: '消费者导航 4 项', fn: navLinks, expect: 4 },
      { label: '购物车角标存在', fn: (d) => d.getElementById('cartBadge') ? 'yes' : 'no', expect: 'yes' },
      { label: 'hero 衣帽间按钮可见', fn: (d) => d.getElementById('heroWardrobe').style.display, expect: '' }
    ]
  },
  {
    name: 'product.html?id=1 · USER',
    page: 'product.html?id=1',
    role: 'USER',
    checks: [
      { label: '标题已渲染', fn: (d) => (d.querySelector('.detail-title') || {}).textContent.trim().length > 0, expect: true },
      { label: '尺码推荐区块存在', fn: (d) => !!d.getElementById('recoBox'), expect: true },
      { label: '购买动作区存在', fn: (d) => d.querySelectorAll('.action-row button').length, expect: 5 },
      { label: '「标记已拥有」按钮', fn: (d) => (d.getElementById('btnWardrobe') || {}).textContent, expect: '标记已拥有' }
    ]
  },
  {
    name: 'product.html?id=12 · USER（外套品类）',
    page: 'product.html?id=12',
    role: 'USER',
    checks: [
      { label: '标题已渲染', fn: (d) => (d.querySelector('.detail-title') || {}).textContent.trim().length > 0, expect: true },
      { label: '尺码 chips > 0', fn: (d) => d.querySelectorAll('.size-chip').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '「标记已拥有」按钮', fn: (d) => !!d.getElementById('btnWardrobe'), expect: true }
    ]
  },
  {
    name: 'product.html?id=13 · USER（连衣裙品类）',
    page: 'product.html?id=13',
    role: 'USER',
    checks: [
      { label: '标题已渲染', fn: (d) => (d.querySelector('.detail-title') || {}).textContent.trim().length > 0, expect: true },
      { label: '尺码推荐已渲染', fn: (d) => d.querySelectorAll('.size-chip').length > 0 ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  {
    name: 'product.html?id=14 · USER（鞋品类）',
    page: 'product.html?id=14',
    role: 'USER',
    checks: [
      { label: '标题已渲染', fn: (d) => (d.querySelector('.detail-title') || {}).textContent.trim().length > 0, expect: true },
      { label: '尺码推荐已渲染', fn: (d) => d.querySelectorAll('.size-chip').length > 0 ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  {
    name: 'product.html?id=1 · MERCHANT（不参与购买）',
    page: 'product.html?id=1',
    role: 'MERCHANT',
    checks: [
      { label: '无购买动作区', fn: (d) => d.querySelectorAll('.action-row').length, expect: 0 },
      { label: '无尺码推荐区', fn: (d) => !!d.getElementById('recoBox'), expect: false },
      { label: '提示不参与购买', fn: (d) => hasText(d, '商家 / 管理员账号不参与购买'), expect: 'yes' },
      { label: '导航为商家组', fn: navLinks, expect: 1 }
    ]
  },

  {
    name: 'wardrobe.html · USER',
    page: 'wardrobe.html',
    role: 'USER',
    checks: [
      { label: '导航角色=USER', fn: navRole, expect: 'USER' },
      { label: '四个 Tab', fn: (d) => d.querySelectorAll('#wbTabs button').length, expect: 4 },
      { label: '衣物卡片 > 0', fn: (d) => d.querySelectorAll('#itemGrid .wb-card').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '衣物统计已渲染', fn: (d) => /件衣物/.test(d.getElementById('wbMeta').textContent) ? 'yes' : 'no', expect: 'yes' },
      { label: '「今天穿什么」按钮', fn: (d) => !!d.getElementById('btnToday'), expect: true },
      { label: '筛选 chip 已渲染', fn: (d) => d.querySelectorAll('#fCategory .chip').length, expect: 8 },
      { label: '无「加载中」卡住', fn: (d) => d.querySelector('#itemGrid').textContent.indexOf('加载中') >= 0 ? 'stuck' : 'ok', expect: 'ok' }
    ]
  },
  {
    name: 'wardrobe.html · USER（切到搭配/补齐）',
    page: 'wardrobe.html',
    role: 'USER',
    act: async (d) => {
      d.querySelector('#wbTabs [data-tab="outfits"]').click();
      await sleep(700);
      d.querySelector('#wbTabs [data-tab="fill"]').click();
    },
    checks: [
      { label: '四区画布 4 格', fn: (d) => d.querySelectorAll('#canvasGrid .zone-card').length, expect: 4 },
      { label: '已保存搭配列表有内容', fn: (d) => d.querySelectorAll('#outfitList .outfit-row').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '缺件补齐候选 > 0', fn: (d) => d.querySelectorAll('#fillList .picker-card').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '补齐卡带「去商城」', fn: (d) => Array.from(d.querySelectorAll('#fillList a')).some((a) => a.textContent.indexOf('去商城') >= 0) ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  {
    name: 'wardrobe.html · 商家（守卫拦截）',
    page: 'wardrobe.html',
    role: 'MERCHANT',
    checks: [
      { label: '守卫提示无权访问', fn: (d) => toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '衣物未渲染', fn: (d) => d.querySelectorAll('#itemGrid .wb-card').length, expect: 0 }
    ]
  },
  {
    name: 'wardrobe.html · 游客（守卫拦截）',
    page: 'wardrobe.html',
    role: null,
    checks: [
      { label: '守卫提示先登录', fn: (d) => toastText(d).indexOf('请先登录') >= 0 ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  {
    name: 'orders.html · USER',
    page: 'orders.html',
    role: 'USER',
    checks: [
      { label: '订单卡片 > 0', fn: (d) => d.querySelectorAll('.order-card').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '显示物流信息', fn: (d) => hasText(d, '顺丰'), expect: 'yes' }
    ]
  },
  {
    name: 'cart.html · USER',
    page: 'cart.html',
    role: 'USER',
    checks: [
      { label: '结算区已渲染', fn: (d) => !!d.getElementById('btnSubmit'), expect: true },
      { label: '合计金额有值', fn: (d) => (d.getElementById('sumTotal').textContent || '').indexOf('¥') === 0, expect: true }
    ]
  },
  {
    name: 'profile.html · USER',
    page: 'profile.html',
    role: 'USER',
    checks: [
      { label: '档案完整提示', fn: (d) => /精准推荐已启用|通用推荐/.test(d.getElementById('completeTag').textContent) ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  {
    name: 'merchant-apply.html · USER',
    page: 'merchant-apply.html',
    role: 'USER',
    checks: [
      { label: '入驻主体存在', fn: (d) => !!d.getElementById('applyBody'), expect: true },
      { label: '入驻状态已渲染', fn: (d) => d.getElementById('applyStatusTag').textContent.trim().length > 0, expect: true },
      { label: '入驻申请表单已渲染', fn: (d) => !!d.getElementById('apShopName'), expect: true }
    ]
  },
  {
    name: 'profile.html · 管理员（守卫拦截）',
    page: 'profile.html',
    role: 'ADMIN',
    checks: [
      { label: '守卫提示无权访问', fn: (d) => toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  /* ---------- 商家工作台 ---------- */
  {
    name: 'merchant.html · MERCHANT',
    page: 'merchant.html',
    role: 'MERCHANT',
    checks: [
      { label: '工作台导航标记', fn: (d) => d.querySelector('.nav-links[data-workbench]') ? 'yes' : 'no', expect: 'yes' },
      { label: '工作台导航无消费者链接', fn: navLinks, expect: 0 },
      { label: '无购物车角标', fn: (d) => d.getElementById('cartBadge') ? 'yes' : 'no', expect: 'no' },
      { label: '6 个面板入口', fn: (d) => d.querySelectorAll('#sideNav button').length, expect: 6 },
      { label: '概览 4 个数字块', fn: (d) => d.querySelectorAll('#panel-overview .stat-box').length, expect: 4 },
      { label: '库存预警区块有内容', fn: (d) => (d.getElementById('stockWarnBox') || {}).textContent.trim().length > 0, expect: true }
    ]
  },
  {
    name: 'merchant.html · MERCHANT（订单/商品面板）',
    page: 'merchant.html',
    role: 'MERCHANT',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="orders"]').click();
      await sleep(900);
    },
    checks: [
      { label: '订单状态 chips', fn: (d) => d.querySelectorAll('#panel-orders [data-status]').length, expect: 4 },
      { label: '订单卡片 > 0', fn: (d) => d.querySelectorAll('#panel-orders .card .card').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '发货按钮存在', fn: (d) => d.querySelectorAll('#panel-orders [data-ship]').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '物流信息已展示', fn: (d) => hasText(d, '物流：'), expect: 'yes' }
    ]
  },
  {
    name: 'merchant.html · MERCHANT（商品管理面板）',
    page: 'merchant.html',
    role: 'MERCHANT',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="products"]').click();
      await sleep(1200);
      const toggle = d.querySelector('#panel-products [data-sku-toggle]');
      if (toggle) toggle.click();
    },
    checks: [
      { label: '商品表格有行', fn: (d) => d.querySelectorAll('#panel-products tbody tr').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '含库存列', fn: (d) => hasText(d, '库存'), expect: 'yes' },
      { label: 'SKU 明细可展开', fn: (d) => d.querySelectorAll('#panel-products [data-sku-row]:not([hidden])').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '行内改价/改库存输入框', fn: (d) => d.querySelectorAll('#panel-products [data-f]').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '「发布商品」入口', fn: (d) => !!d.getElementById('btnOpenPublish'), expect: true }
    ]
  },
  {
    name: 'merchant.html · USER（守卫拦截）',
    page: 'merchant.html',
    role: 'USER',
    checks: [
      { label: '守卫提示无权访问', fn: (d) => toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  /* ---------- 管理后台 ---------- */
  {
    name: 'admin.html · ADMIN',
    page: 'admin.html',
    role: 'ADMIN',
    checks: [
      { label: '工作台导航标记', fn: (d) => d.querySelector('.nav-links[data-workbench]') ? 'yes' : 'no', expect: 'yes' },
      { label: '无消费者导航项', fn: navLinks, expect: 0 },
      { label: '7 个面板入口', fn: (d) => d.querySelectorAll('#sideNav button').length, expect: 7 },
      { label: '概览数字块 8 个', fn: (d) => d.querySelectorAll('#panel-overview .stat-box').length, expect: 8 }
    ]
  },
  {
    name: 'admin.html · ADMIN（商家管理面板）',
    page: 'admin.html',
    role: 'ADMIN',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="merchant"]').click();
      await sleep(1200);
    },
    checks: [
      { label: '「入驻审核」区块', fn: (d) => hasText(d, '入驻审核'), expect: 'yes' },
      { label: '「商家列表」区块', fn: (d) => hasText(d, '商家列表'), expect: 'yes' },
      { label: '商家表格有行', fn: (d) => d.querySelectorAll('#panel-merchant .table tbody tr').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '含店铺资料列（只读）', fn: (d) => hasText(d, '店铺资料'), expect: 'yes' }
    ]
  },
  {
    name: 'admin.html · ADMIN（用户管理面板）',
    page: 'admin.html',
    role: 'ADMIN',
    act: async (d) => {
      d.querySelector('#sideNav [data-panel="users"]').click();
      await sleep(1000);
    },
    checks: [
      { label: '用户表有行', fn: (d) => d.querySelectorAll('#panel-users tbody tr').length > 0 ? 'yes' : 'no', expect: 'yes' },
      { label: '含角色列', fn: (d) => hasText(d, '角色'), expect: 'yes' },
      { label: '角色中文名已渲染', fn: (d) => /管理员|商家|用户/.test(d.getElementById('panel-users').textContent) ? 'yes' : 'no', expect: 'yes' }
    ]
  },
  {
    name: 'admin.html · MERCHANT（守卫拦截）',
    page: 'admin.html',
    role: 'MERCHANT',
    checks: [
      { label: '守卫提示无权访问', fn: (d) => toastText(d).indexOf('无权访问') >= 0 ? 'yes' : 'no', expect: 'yes' }
    ]
  }
];

(async () => {
  const cookies = {
    USER: await token('user1', '123456'),
    MERCHANT: await token('merchant1', '123456'),
    ADMIN: await token('admin', '123456')
  };

  // 先造一张待发货订单，商家端「发货」按钮才有可测数据
  const shippable = await prepareShippableOrder(cookies.USER);
  console.log('准备待发货订单：' + (shippable ? '#' + shippable : '未创建'));

  let failed = 0;
  let total = 0;
  let errorPages = 0;

  for (const c of CASES) {
    const { results, errors } = await run(c, c.role ? cookies[c.role] : null);
    console.log('\n== ' + c.name);
    results.forEach((r) => {
      total++;
      console.log(`  ${r.ok ? 'PASS' : 'FAIL'}  ${r.label} => ${r.actual}`);
      if (!r.ok) failed++;
    });
    if (errors.length) {
      errorPages++;
      console.log('  -- 运行时错误:');
      errors.slice(0, 5).forEach((e) => console.log('     ' + e));
    }
    console.log(`  -- 控制台错误数: ${errors.length}`);
  }

  console.log(`\n断言 ${total} 条，失败 ${failed} 条；含控制台错误页面 ${errorPages} 个`);
  process.exit(failed || errorPages ? 1 : 0);
})();
