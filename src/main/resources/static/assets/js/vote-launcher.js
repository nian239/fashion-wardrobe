/* ============================================================
   帮我选投票发起器：商品详情 / 收藏 / 衣橱衣物三处共用。
   只做最小功能接线：弹窗收集标题、问题、2-3 个选项后调用 /api/votes。
   ============================================================ */
(function (global) {
  const MAX = 3;

  function rowHtml(fixed, sourceType, sourceId, label, index) {
    if (fixed) {
      return `<div class="vote-opt" data-fixed="1">
        <input type="hidden" class="optType" value="${UI.esc(sourceType)}">
        <input type="hidden" class="optId" value="${UI.esc(sourceId)}">
        <input class="input optLabel" value="${UI.esc(label)}" aria-label="选项${index}" readonly>
        <span class="vote-opt-src">${sourceType === 'PRODUCT' ? '商品' : '我的衣物'}</span>
      </div>`;
    }
    return `<div class="vote-opt" data-fixed="0">
      <select class="input optType" aria-label="选项${index}来源">
        <option value="PRODUCT">商品</option>
        <option value="WARDROBE_ITEM">我的衣物</option>
      </select>
      <input class="input optId" type="number" min="1" placeholder="来源ID" aria-label="选项${index}来源ID">
      <input class="input optLabel" placeholder="选项文案（可留空取来源名称）" aria-label="选项${index}文案">
    </div>`;
  }

  async function open(sourceType, sourceId, label) {
    if (!['PRODUCT', 'WARDROBE_ITEM'].includes(sourceType) || !sourceId) {
      UI.toast('缺少投票来源', 'error');
      return;
    }
    const session = await UI.me();
    const role = session && session.user ? session.user.role : 'GUEST';
    if (role !== 'USER') {
      UI.requireLogin('请先登录后再发起帮我选投票');
      return;
    }

    UI.modal(`
      <h3>发起帮我选</h3>
      <p class="sub">把选择交给其他人，票数只作展示，不影响榜单。</p>
      <label>标题</label>
      <input class="input" id="voteTitle" maxlength="100" placeholder="例如：通勤外套选哪件">
      <label>想问大家的问题</label>
      <input class="input" id="voteQuestion" maxlength="500" placeholder="例如：明天面试穿哪件更稳？">
      <label>候选（2-3 个）</label>
      <div id="voteOptions">
        ${rowHtml(true, sourceType, sourceId, label || '候选项', 1)}
        ${rowHtml(false, '', '', '', 2)}
      </div>
      <button type="button" class="btn btn-ghost" id="btnAddVoteOption">＋ 再加一个选项</button>
      <div class="modal-foot">
        <button type="button" class="btn btn-ghost" id="btnCancelVote">取消</button>
        <button type="button" class="btn btn-rose" id="btnSubmitVote">发起投票</button>
      </div>`, (mask) => {
      const box = mask.querySelector('#voteOptions');
      mask.querySelector('#btnCancelVote').onclick = () => UI.close();
      mask.querySelector('#btnAddVoteOption').onclick = () => {
        if (box.querySelectorAll('.vote-opt').length >= MAX) {
          UI.toast('最多 3 个选项', 'error');
          return;
        }
        box.insertAdjacentHTML('beforeend',
          rowHtml(false, '', '', '', box.querySelectorAll('.vote-opt').length + 1));
      };
      mask.querySelector('#btnSubmitVote').onclick = async () => {
        const options = Array.from(box.querySelectorAll('.vote-opt')).map((row) => ({
          sourceType: row.querySelector('.optType').value,
          sourceId: Number(row.querySelector('.optId').value),
          optionLabel: (row.querySelector('.optLabel').value || '').trim()
        }));
        const payload = {
          title: (mask.querySelector('#voteTitle').value || '').trim(),
          question: (mask.querySelector('#voteQuestion').value || '').trim(),
          options
        };
        try {
          const vote = await API.createVote(payload);
          UI.close();
          location.href = '/vote.html?id=' + vote.id;
        } catch (e) {
          UI.handleApiError(e);
        }
      };
    });
  }

  global.VoteLauncher = { open };
})(window);
