// SPDX-License-Identifier: GPL-3.0-only
(() => {
  if (location.origin !== 'https://www.iesdouyin.com' ||
      location.pathname !== '/share/video/WORK_ID/' || window !== top) return null;
  const all = Array.from(document.querySelectorAll('video'));
  // The mobile player can render a single zero-sized video through a canvas.
  const videos = all.length === 1 ? all : all.filter(v => {
    const b = v.getBoundingClientRect();
    return b.width > 0 && b.height > 0 && b.top < innerHeight && b.bottom > 0 &&
      b.left < innerWidth && b.right > 0 && getComputedStyle(v).visibility === 'visible';
  });
  if (videos.length !== 1) return null;
  const v = videos[0];
  if (v.mediaKeys || v.srcObject || v.error) return null;
  v.muted = true;
  if (v.paused) { v.play().catch(() => {}); return null; }
  if (v.readyState < 2 || !(v.currentTime > 0) || !v.videoWidth ||
      !Number.isFinite(v.duration) || !v.currentSrc.startsWith('https://') ||
      v.currentSrc.length > 8192) return null;
  const queue = [window._ROUTER_DATA];
  let media;
  for (let n = 0; queue.length && n < 5000; n++) {
    const obj = queue.pop();
    if (!obj || typeof obj !== 'object') continue;
    if (String(obj.aweme_id || obj.awemeId) === 'WORK_ID' && obj.video) {
      if (obj.is_paid || obj.is_delete || obj.is_live || obj.live_replay_info ||
          obj.video.is_drm || obj.video.is_encrypted) return null;
      media = obj.video;
      break;
    }
    for (const child of Object.values(obj)) {
      if (queue.length < 5000 && child && typeof child === 'object') queue.push(child);
    }
  }
  return {src:v.currentSrc, width:v.videoWidth, height:v.videoHeight,
          duration:Math.round(v.duration * 1000), originalMs:media?.duration,
          uri:(media?.play_addr || media?.playAddr)?.uri};
})()
