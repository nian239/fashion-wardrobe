/* ============================================================
   二维拼图：固定版式四区域（上装 / 下装 / 包袋 / 首饰）
   只做叠放与等比适配，不做智能抠图 —— 与文档「风险与降级」一致
   ============================================================ */
(function (global) {
  const W = 900;
  const H = 1200;

  const ZONES = {
    TOP: { x: 60, y: 96, w: 400, h: 596 },
    BOTTOM: { x: 480, y: 96, w: 360, h: 596 },
    BAG: { x: 60, y: 716, w: 360, h: 380 },
    ACCESSORY: { x: 440, y: 716, w: 400, h: 380 }
  };

  function loadImage(src) {
    return new Promise((resolve) => {
      const img = new Image();
      img.crossOrigin = 'anonymous';
      img.onload = () => resolve(img);
      img.onerror = () => resolve(null);
      img.src = src;
    });
  }

  function roundRect(ctx, x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  function drawContain(ctx, img, zone) {
    const ratio = Math.min(zone.w / img.width, zone.h / img.height);
    const w = img.width * ratio;
    const h = img.height * ratio;
    const x = zone.x + (zone.w - w) / 2;
    const y = zone.y + (zone.h - h) / 2;
    ctx.drawImage(img, x, y, w, h);
  }

  /**
   * @param {Object} items {TOP, BOTTOM, BAG, ACCESSORY} => imageUrl
   * @param {Object} options {title}
   * @returns {Promise<string>} PNG dataURL
   */
  async function compose(items, options = {}) {
    const canvas = document.createElement('canvas');
    canvas.width = W;
    canvas.height = H;
    const ctx = canvas.getContext('2d');

    // 底色
    const bg = ctx.createLinearGradient(0, 0, W, H);
    bg.addColorStop(0, '#fdfaf6');
    bg.addColorStop(1, '#f4ece4');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, W, H);

    // 顶部标识
    ctx.fillStyle = 'rgba(31,29,27,0.55)';
    ctx.font = '600 26px "PingFang SC", "Microsoft YaHei", sans-serif';
    ctx.fillText(options.title || 'MY LOOK', 60, 66);
    ctx.fillStyle = 'rgba(176,95,92,0.85)';
    ctx.fillRect(60, 78, 46, 3);

    for (const key of Object.keys(ZONES)) {
      const zone = ZONES[key];
      const url = items[key];
      ctx.save();
      ctx.shadowColor = 'rgba(120,95,75,0.10)';
      ctx.shadowBlur = 22;
      ctx.shadowOffsetY = 10;
      ctx.fillStyle = '#ffffff';
      roundRect(ctx, zone.x, zone.y, zone.w, zone.h, 26);
      ctx.fill();
      ctx.restore();

      if (url) {
        const img = await loadImage(url);
        if (img) {
          ctx.save();
          roundRect(ctx, zone.x, zone.y, zone.w, zone.h, 26);
          ctx.clip();
          drawContain(ctx, img, zone);
          ctx.restore();
        }
      } else {
        ctx.save();
        ctx.fillStyle = 'rgba(140,128,120,0.35)';
        ctx.font = '400 22px "PingFang SC", sans-serif';
        ctx.textAlign = 'center';
        const label = { TOP: '上装', BOTTOM: '下装', BAG: '包袋', ACCESSORY: '首饰' }[key];
        ctx.fillText('待搭配 ' + label, zone.x + zone.w / 2, zone.y + zone.h / 2);
        ctx.restore();
      }
    }

    // 底部装饰线
    ctx.strokeStyle = 'rgba(31,29,27,0.12)';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(60, 1140);
    ctx.lineTo(840, 1140);
    ctx.stroke();
    ctx.fillStyle = 'rgba(140,128,120,0.75)';
    ctx.font = '400 20px "PingFang SC", sans-serif';
    ctx.fillText(options.footer || '衣橱 CLOSET · 智能穿搭', 60, 1176);

    return canvas.toDataURL('image/png');
  }

  global.OutfitCanvas = { compose, ZONES, W, H };
})(window);
