package com.aistudio.codevideo.engine

object CompositionWebViewHtml {
    fun buildHtml(): String = """<!doctype html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<style>
  html, body {
    margin: 0; padding: 0; width: 100%; height: 100%;
    background: #000; overflow: hidden;
    display: flex; align-items: center; justify-content: center;
  }
  canvas {
    display: block;
    max-width: 100%;
    max-height: 100%;
    object-fit: contain;
    background: #000;
  }
</style>
</head>
<body>
<canvas id="cv" width="720" height="720"></canvas>
<script>
const cv = document.getElementById('cv');
const ctx = cv.getContext('2d', { willReadFrequently: true });

const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const lerp = (a, b, x) => a + (b - a) * x;
const prog = (t, a, b) => clamp((t - a) / ((b - a) || 1e-9));
const easeIn = p => p * p * p;
const easeOut = p => 1 - Math.pow(1 - p, 3);
const easeInOut = p => (p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2);
const rnd = (i, k = 0) => { const s = Math.sin(i * 127.1 + k * 311.7) * 43758.5453; return s - Math.floor(s); };
const TAU = Math.PI * 2;
const NO_CAPTION = { active: false, text: '', index: -1, start: 0, end: 0, p: 0, a: 0, words: [], word: -1 };

let currentFn = null;
let currentProps = {};
let currentCaps = [];
let currentW = 720, currentH = 720, currentD = 5;
let rafId = null;
let playing = false;
let playStart = 0;

function fitImage(img, x, y, w, h, cover) {
  if (!img || !img.naturalWidth) return;
  const r = (cover ? Math.max : Math.min)(w / img.naturalWidth, h / img.naturalHeight);
  const iw = img.naturalWidth * r, ih = img.naturalHeight * r;
  ctx.save(); ctx.beginPath(); ctx.rect(x, y, w, h); ctx.clip();
  ctx.drawImage(img, x + (w - iw) / 2, y + (h - ih) / 2, iw, ih);
  ctx.restore();
}

function wrapText(text, maxW) {
  const words = String(text).split(/\s+/).filter(Boolean);
  const lines = [];
  let cur = '';
  for (const w of words) {
    const test = cur ? cur + ' ' + w : w;
    if (cur && ctx.measureText(test).width > maxW) { lines.push(cur); cur = w; } else cur = test;
  }
  if (cur) lines.push(cur);
  return lines;
}

function captionAt(t) {
  if (!currentCaps.length) return NO_CAPTION;
  let i = -1;
  for (let k = 0; k < currentCaps.length; k++) {
    if (t >= currentCaps[k].start && t < currentCaps[k].end) { i = k; break; }
    if (currentCaps[k].start > t) break;
  }
  if (i < 0) return NO_CAPTION;
  const s = currentCaps[i];
  const dur = s.end - s.start;
  const fade = Math.min(0.15, dur / 3);
  let word = -1;
  const words = (s.words || []).map((w, k) => {
    const on = t >= w.start, now = on && t < w.end;
    if (now) word = k;
    return { w: w.w, start: w.start, end: w.end, p: clamp((t - w.start) / Math.max(0.001, w.end - w.start)), on, now };
  });
  return {
    active: true, text: s.text, index: i, start: s.start, end: s.end,
    p: clamp((t - s.start) / dur), a: clamp(Math.min((t - s.start) / fade, (s.end - t) / fade)),
    words, word
  };
}

function compileCode(code) {
  return new Function(
    'ctx', 't', 'W', 'H', 'D', 'P', 'C', 'captions',
    'TAU', 'clamp', 'lerp', 'prog', 'easeIn', 'easeOut', 'easeInOut', 'rnd', 'fitImage', 'wrapText',
    code
  );
}

window.cvSetup = function(code, propsJson, capsJson, w, h, d) {
  try {
    currentW = w; currentH = h; currentD = d;
    if (cv.width !== w) cv.width = w;
    if (cv.height !== h) cv.height = h;
    currentProps = JSON.parse(propsJson || '{}');
    currentCaps = JSON.parse(capsJson || '[]');
    currentFn = compileCode(code);
    window.cvDraw(0);
    return 'OK';
  } catch (e) {
    return 'ERR:' + e.message;
  }
};

window.cvDraw = function(t) {
  if (!currentFn) return 'ERR:Belum dikompilasi';
  try {
    ctx.save();
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.globalAlpha = 1;
    ctx.globalCompositeOperation = 'source-over';
    currentFn(
      ctx, t, currentW, currentH, currentD, currentProps, captionAt(t), currentCaps,
      TAU, clamp, lerp, prog, easeIn, easeOut, easeInOut, rnd, fitImage, wrapText
    );
    ctx.restore();
    return 'OK';
  } catch (e) {
    ctx.restore();
    return 'ERR:' + e.message;
  }
};

window.cvDrawAndCapture = function(t) {
  const res = window.cvDraw(t);
  if (res !== 'OK') return res;
  try {
    return cv.toDataURL('image/jpeg', 0.92);
  } catch (e) {
    return 'ERR:' + e.message;
  }
};

window.cvPlay = function() {
  if (playing) return;
  playing = true;
  playStart = performance.now();
  function tick(now) {
    if (!playing) return;
    const elapsed = ((now - playStart) / 1000) % Math.max(0.1, currentD);
    window.cvDraw(elapsed);
    rafId = requestAnimationFrame(tick);
  }
  rafId = requestAnimationFrame(tick);
};

window.cvStop = function() {
  playing = false;
  if (rafId != null) { cancelAnimationFrame(rafId); rafId = null; }
};
</script>
</body>
</html>
"""
}
