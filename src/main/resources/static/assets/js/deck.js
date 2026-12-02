/* ============================================================
   滑卡卡片流：右键「加入这套」，左滑「下一张」
   支持鼠标/触控拖拽；动画失败也不影响功能（按钮始终可用）
   ============================================================ */
(function (global) {
  function createDeck(stage, handlers) {
    let cards = [];
    let index = 0;
    let busy = false;

    function html(card, i) {
      const depth = i - index;
      if (depth < 0 || depth > 2) return '';
      const scale = 1 - depth * 0.045;
      const y = depth * 10;
      return `
        <div class="swipe-card" data-i="${i}" style="transform: translateY(${y}px) scale(${scale}); z-index:${10 - depth}; opacity:${depth === 2 ? .6 : 1}">
          <img src="${escapeHtml(card.imageUrl || '')}" alt="${escapeHtml(card.name)}" draggable="false" loading="lazy">
          <div class="sc-info">
            <b>${escapeHtml(card.name)}</b>
            <div class="row">
              <small>${escapeHtml(card.colorName || card.color || '')} · ${escapeHtml(card.categoryName || '')}</small>
              <small>¥${Number(card.price || 0).toFixed(0)}</small>
            </div>
            <span class="harmony-badge">协调度 ${card.harmonyScore} · ${escapeHtml(card.reason || '')}</span>
          </div>
        </div>`;
    }

    function escapeHtml(s) {
      return String(s == null ? '' : s).replace(/[&<>"']/g, (m) =>
        ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[m]));
    }

    function render() {
      stage.innerHTML = cards.map(html).join('');
      const top = stage.querySelector(`.swipe-card[data-i="${index}"]`);
      if (top) bindDrag(top);
      if (!cards[index] && handlers.onEnd) handlers.onEnd();
    }

    function bindDrag(el) {
      let startX = 0;
      let startY = 0;
      let dx = 0;
      let dy = 0;
      let dragging = false;

      el.addEventListener('pointerdown', (e) => {
        if (busy) return;
        dragging = true;
        startX = e.clientX;
        startY = e.clientY;
        el.setPointerCapture(e.pointerId);
        el.style.transition = 'none';
      });

      el.addEventListener('pointermove', (e) => {
        if (!dragging) return;
        dx = e.clientX - startX;
        dy = e.clientY - startY;
        const rot = dx / 18;
        el.style.transform = `translate(${dx}px, ${dy}px) rotate(${rot}deg)`;
      });

      const end = () => {
        if (!dragging) return;
        dragging = false;
        el.style.transition = 'transform .3s ease, opacity .3s ease';
        if (dx > 90) {
          fly(el, 1, () => choose());
        } else if (dx < -90) {
          fly(el, -1, () => skip());
        } else {
          el.style.transform = '';
        }
        dx = 0; dy = 0;
      };

      el.addEventListener('pointerup', end);
      el.addEventListener('pointercancel', end);
    }

    function fly(el, dir, done) {
      busy = true;
      el.style.transform = `translate(${dir * 620}px, -30px) rotate(${dir * 22}deg)`;
      el.style.opacity = '0';
      setTimeout(() => { busy = false; done(); }, 260);
    }

    function advance() {
      index += 1;
      if (index >= cards.length) {
        stage.innerHTML = '<div class="empty" style="height:100%;display:grid;place-items:center">这一轮卡片看完啦</div>';
        if (handlers.onEnd) handlers.onEnd();
        return;
      }
      render();
    }

    function choose() {
      const card = cards[index];
      // onSelect 允许返回 Promise：等业务落库完成后再翻下一张，避免页面状态竞态
      const result = card && handlers.onSelect ? handlers.onSelect(card) : null;
      if (result && typeof result.then === 'function') {
        busy = true;
        result.finally(() => {
          busy = false;
          advance();
        });
        return;
      }
      advance();
    }

    function skip() {
      const card = cards[index];
      if (card && handlers.onSkip) handlers.onSkip(card);
      advance();
    }

    return {
      load(list) {
        cards = list || [];
        index = 0;
        busy = false;
        if (!cards.length) {
          stage.innerHTML = '<div class="empty" style="height:100%;display:grid;place-items:center">暂无候选卡片</div>';
          if (handlers.onEnd) handlers.onEnd();
          return;
        }
        render();
      },
      choose,
      skip,
      current: () => cards[index],
      remaining: () => Math.max(cards.length - index, 0)
    };
  }

  global.createDeck = createDeck;
})(window);
