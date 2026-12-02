/* ============================================================
   商品图册组件：多图上传 / 预览 / 排序 / 设封面 / 删除
   - 文件类型与大小前端先校验，再走后端（后端还有魔数校验）
   - 单商品最多 8 张，与后端上限一致
   ============================================================ */
(function (global) {
  const MAX_IMAGES = 8;
  const MAX_BYTES = 8 * 1024 * 1024;
  const ALLOWED = ['image/jpeg', 'image/png', 'image/gif', 'image/webp'];

  /**
   * 创建图册编辑器
   * @param {HTMLElement} host 容器
   * @param {Object} opts 配置：{ max, onUpload(file), onDelete(item), onCover(item), onReorder(items), items, coverUrl }
   * @returns {Object} { items, urls(), setItems() }
   */
  function create(host, opts) {
    opts = opts || {};
    const max = opts.max || MAX_IMAGES;
    const state = {
      items: (opts.items || []).slice(),
      coverUrl: opts.coverUrl || ''
    };

    function urls() {
      return state.items.map((it) => it.url);
    }

    function render() {
      const count = state.items.length;
      host.innerHTML = `
        <div class="gal-toolbar">
          <input type="file" id="galFile" accept="image/jpeg,image/png,image/gif,image/webp" multiple>
          <button type="button" class="btn btn-ghost btn-sm" id="galPick">选择图片</button>
          <span class="gal-count" id="galCount">${count}/${max}</span>
          <span class="gal-hint">支持 jpg/png/webp/gif，单张不超过 8MB，最多 ${max} 张</span>
        </div>
        <div class="gal-list" id="galList"></div>`;
      const list = host.querySelector('#galList');
      if (!state.items.length) {
        list.innerHTML = '<div class="gal-empty">还没有图片，上传后可设为封面并排序</div>';
      } else {
        list.innerHTML = state.items.map((it, i) => `
          <div class="gal-item${it.url === state.coverUrl ? ' cover' : ''}" data-i="${i}">
            <img src="${UI.esc(it.url)}" alt="图 ${i + 1}" loading="lazy">
            <div class="gal-meta">
              <span>${it.url === state.coverUrl ? '封面' : '#' + (i + 1)}</span>
              <button type="button" data-act="cover" title="设为封面">封面</button>
              <button type="button" data-act="up" title="上移">上移</button>
              <button type="button" data-act="down" title="下移">下移</button>
              <button type="button" data-act="del" title="删除">删除</button>
            </div>
          </div>`).join('');
      }
      const fileInput = host.querySelector('#galFile');
      const pickBtn = host.querySelector('#galPick');
      if (pickBtn) pickBtn.onclick = () => fileInput.click();
      if (fileInput) {
        fileInput.onchange = () => {
          const files = Array.from(fileInput.files || []);
          fileInput.value = '';
          files.forEach(uploadOne);
        };
      }
      list.onclick = (e) => onClick(e);
    }

    async function uploadOne(file) {
      if (state.items.length >= max) {
        UI.toast('最多只能上传 ' + max + ' 张图片', 'error');
        return;
      }
      if (!ALLOWED.includes(String(file.type || '').toLowerCase())) {
        UI.toast('仅支持 jpg / png / webp / gif 格式的图片', 'error');
        return;
      }
      if (file.size > MAX_BYTES) {
        UI.toast('单张图片不能超过 8MB', 'error');
        return;
      }
      try {
        const result = await opts.onUpload(file);
        if (!result || !result.url) {
          UI.toast('上传失败，请重试', 'error');
          return;
        }
        state.items.push({ id: result.id === undefined ? null : result.id, url: result.url });
        if (!state.coverUrl) {
          state.coverUrl = result.url;
        }
        render();
      } catch (err) {
        UI.handleApiError(err);
      }
    }

    async function onClick(e) {
      const btn = e.target.closest('button[data-act]');
      if (!btn) return;
      const wrap = btn.closest('.gal-item');
      if (!wrap) return;
      const idx = Number(wrap.dataset.i);
      const item = state.items[idx];
      if (!item) return;
      const act = btn.dataset.act;
      if (act === 'del') {
        const ok = await UI.confirm('确认删除这张图片？');
        if (!ok) return;
        try {
          if (opts.onDelete) await opts.onDelete(item);
          state.items.splice(idx, 1);
          if (state.coverUrl === item.url) {
            state.coverUrl = state.items.length ? state.items[0].url : '';
          }
          render();
        } catch (err) { UI.handleApiError(err); }
        return;
      }
      if (act === 'cover') {
        try {
          if (opts.onCover) await opts.onCover(item);
          state.coverUrl = item.url;
          render();
        } catch (err) { UI.handleApiError(err); }
        return;
      }
      if (act === 'up' || act === 'down') {
        const target = act === 'up' ? idx - 1 : idx + 1;
        if (target < 0 || target >= state.items.length) return;
        const tmp = state.items[idx];
        state.items[idx] = state.items[target];
        state.items[target] = tmp;
        try {
          if (opts.onReorder) await opts.onReorder(state.items);
        } catch (err) { UI.handleApiError(err); }
        render();
      }
    }

    render();
    return {
      get items() { return state.items; },
      urls,
      setItems(items, coverUrl) {
        state.items = (items || []).slice();
        if (coverUrl !== undefined && coverUrl !== null) {
          state.coverUrl = coverUrl;
        }
        render();
      },
      get coverUrl() { return state.coverUrl; }
    };
  }

  global.Gallery = { create, MAX_IMAGES, MAX_BYTES, ALLOWED };
})(window);
