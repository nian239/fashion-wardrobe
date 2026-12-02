/* ============================================================
   搭配候选抽屉（wardrobe-picker.js）
   - 候选源只有「我的衣物」：调 /api/wardrobe/candidates，不碰商库
   - 上装区（TOP）同时收 TOP 与 DRESS：接口本身只按单一 category 过滤，
     所以前端分两次查询再合并排序；选中连衣裙后由页面锁定下装区
   ============================================================ */
(function (global) {
  const ZONE_META = {
    TOP: { title: '选择上装', hint: '上装或连衣裙都行；选中连衣裙后下装区会自动锁定' },
    BOTTOM: { title: '选择下装', hint: '按与已选上装的颜色协调度降序排列' },
    BAG: { title: '选择包袋', hint: '按与已选上装的颜色协调度降序排列' },
    ACCESSORY: { title: '选择配饰', hint: '按与已选上装的颜色协调度降序排列' }
  };

  const EMPTY_TEXT = {
    TOP: '还没有可用的上装或连衣裙，先去商品页「标记已拥有」，或手动录入一件',
    BOTTOM: '还没有可用的下装，先去商品页「标记已拥有」，或手动录入一件',
    BAG: '还没有可用的包袋，先去商品页「标记已拥有」，或手动录入一件',
    ACCESSORY: '还没有可用的配饰，先去商品页「标记已拥有」，或手动录入一件'
  };

  /** 按协调分降序合并（同分按 id 降序，与后端排序规则一致） */
  function mergeByScore(list) {
    return list.slice().sort((a, b) => {
      const diff = (b.sortScore || 0) - (a.sortScore || 0);
      if (diff !== 0) return diff;
      return (b.itemId || 0) - (a.itemId || 0);
    });
  }

  /**
   * 拉取某个区的候选衣物。
   * @param {string} zone TOP/BOTTOM/BAG/ACCESSORY
   * @param {number|null} anchorItemId 已选上装 id（作为颜色锚点）
   * @param {number} size 期望条数
   * @returns {Promise<Array>} 候选列表（失败时返回空数组，由页面展示空态）
   */
  async function fetchCandidates(zone, anchorItemId, size) {
    const base = { size: size || 12 };
    if (zone === 'TOP') {
      const [tops, dresses] = await Promise.all([
        API.candidates({ ...base, category: 'TOP' }).catch(() => ({ list: [] })),
        API.candidates({ ...base, category: 'DRESS' }).catch(() => ({ list: [] }))
      ]);
      return mergeByScore([].concat(tops && tops.list ? tops.list : [], dresses && dresses.list ? dresses.list : []));
    }
    const params = { ...base, category: zone };
    if (anchorItemId) params.topItemId = anchorItemId;
    const res = await API.candidates(params).catch(() => ({ list: [] }));
    return (res && res.list) || [];
  }

  function ensureMask() {
    let mask = document.getElementById('pickerMask');
    if (!mask) {
      mask = document.createElement('div');
      mask.id = 'pickerMask';
      mask.className = 'picker-mask';
      document.body.appendChild(mask);
      mask.addEventListener('click', (e) => { if (e.target === mask) close(); });
    }
    return mask;
  }

  function close() {
    const mask = document.getElementById('pickerMask');
    if (mask) mask.classList.remove('show');
  }

  function cardHtml(c) {
    const isDress = c.category === 'DRESS';
    const score = c.sortScore == null ? '' : ` · 匹配 ${c.sortScore}`;
    return `
      <div class="picker-card" data-item="${c.itemId}">
        ${UI.itemMedia({ imageUrl: c.imageUrl, colorCode: c.colorCode, category: c.category, name: c.name }, c.name)}
        <div class="pk-body">
          <b>${UI.esc(c.name)}</b>
          <small>${isDress ? '连衣裙' : UI.categoryLabel(c.category)} · ${UI.colorLabel(c.colorCode)}${score}</small>
          <small style="display:block;color:var(--muted)">${UI.esc(c.reason || '')}</small>
        </div>
      </div>`;
  }

  /**
   * 打开候选抽屉。
   * @param {string} zone TOP/BOTTOM/BAG/ACCESSORY
   * @param {Object} options { anchorItemId, onPick }
   */
  async function open(zone, options = {}) {
    const meta = ZONE_META[zone] || { title: '选择单品', hint: '' };
    const mask = ensureMask();
    mask.innerHTML = `
      <div class="picker">
        <div class="picker-head">
          <div>
            <h3 style="font-size:17px">${UI.esc(meta.title)}</h3>
            <p class="sub" style="margin:4px 0 0;font-size:12px">${UI.esc(meta.hint)}</p>
          </div>
          <button class="linkbtn" id="pickerClose">关闭</button>
        </div>
        <div id="pickerBody"><div class="loading-row" style="grid-template-columns:repeat(4,1fr)">
          <div class="skeleton"></div><div class="skeleton"></div><div class="skeleton"></div><div class="skeleton"></div>
        </div></div>
      </div>`;
    mask.classList.add('show');
    mask.querySelector('#pickerClose').onclick = close;

    const body = mask.querySelector('#pickerBody');
    const list = await fetchCandidates(zone, options.anchorItemId, 12);

    if (!list.length) {
      body.innerHTML = `<div class="empty">${UI.esc(EMPTY_TEXT[zone] || '还没有可用单品')}<br>
        <a href="/index.html" style="color:var(--rose)">去商城逛逛 →</a></div>`;
      return;
    }

    body.innerHTML = `<div class="picker-grid">${list.map(cardHtml).join('')}</div>`;
    body.querySelectorAll('[data-item]').forEach((el) => {
      el.onclick = () => {
        const picked = list.find((c) => String(c.itemId) === String(el.dataset.item));
        close();
        if (picked && typeof options.onPick === 'function') options.onPick(picked);
      };
    });
  }

  global.WardrobePicker = { open, close, fetchCandidates, ZONE_META };
})(window);
