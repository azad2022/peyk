/**
 * PEYK RACING — Procedural Textures, Alpha Leaf Cards, Persian Road/Shop Signs & Modular Buildings
 * All textures <= 512x512, zero external URLs, cached & reused across track rebuilds.
 */
import * as THREE from '../libs/three.module.js';
import { mulberry32 } from './worldValidator.js';

export const ASSET_TEX_CACHE = {
  road: {},
  rough: {},
  bump: {},
  shoulder: {},
  terrain: {},
  checkered: null,
  chevron: null,
  sign: {},
  shopSign: [],
  facade: {},
  houseWall: null,
  roof: null,
  pineCard: null,
  palmCard: null,
  grassCard: null,
  smoke: null,
  glow: null
};

export function makeSmokeTexture() {
  if (ASSET_TEX_CACHE.smoke) return ASSET_TEX_CACHE.smoke;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 128;
  const ctx = c.getContext('2d');
  const lobes = [
    { x: 64, y: 64, r: 52, a: 0.72 },
    { x: 46, y: 54, r: 34, a: 0.48 },
    { x: 84, y: 56, r: 32, a: 0.44 },
    { x: 56, y: 80, r: 32, a: 0.40 },
    { x: 78, y: 78, r: 30, a: 0.36 }
  ];
  lobes.forEach((l) => {
    const g = ctx.createRadialGradient(l.x, l.y, 2, l.x, l.y, l.r);
    g.addColorStop(0.0, `rgba(255,255,255,${l.a})`);
    g.addColorStop(0.45, `rgba(242,245,250,${l.a * 0.55})`);
    g.addColorStop(1.0, 'rgba(255,255,255,0)');
    ctx.fillStyle = g;
    ctx.beginPath(); ctx.arc(l.x, l.y, l.r, 0, Math.PI * 2); ctx.fill();
  });
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.smoke = tex;
  return tex;
}

export function makeGlowTexture() {
  if (ASSET_TEX_CACHE.glow) return ASSET_TEX_CACHE.glow;
  const c = document.createElement('canvas');
  c.width = 96; c.height = 96;
  const ctx = c.getContext('2d');
  const g = ctx.createRadialGradient(48, 48, 2, 48, 48, 46);
  g.addColorStop(0.0, 'rgba(255,255,255,1.0)');
  g.addColorStop(0.22, 'rgba(255,248,220,0.85)');
  g.addColorStop(0.55, 'rgba(255,220,160,0.28)');
  g.addColorStop(1.0, 'rgba(255,200,120,0.0)');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, 96, 96);
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.glow = tex;
  return tex;
}

export function makeRoadTexture(surface, laneCount = 2) {
  const key = `${surface}_${laneCount}`;
  if (ASSET_TEX_CACHE.road[key]) return ASSET_TEX_CACHE.road[key];
  const rand = mulberry32(surface === 'dirt' ? 202 : (surface === 'wet_asphalt' ? 303 : 101 + laneCount * 7));
  const c = document.createElement('canvas');
  c.width = 512; c.height = 512;
  const ctx = c.getContext('2d');
  const isDirt = surface === 'dirt';
  const isWet = surface === 'wet_asphalt';

  ctx.fillStyle = isDirt ? '#9b7045' : (isWet ? '#171c26' : '#262b33');
  ctx.fillRect(0, 0, 512, 512);

  // Subtle base tonal bands & tire wear grooves matching laneCount
  const edgeGrad = ctx.createLinearGradient(0, 0, 512, 0);
  if (isDirt) {
    edgeGrad.addColorStop(0.0, 'rgba(130, 88, 50, 0.55)');
    edgeGrad.addColorStop(0.16, 'rgba(110, 74, 42, 0.0)');
    edgeGrad.addColorStop(0.5, 'rgba(210, 165, 115, 0.16)');
    edgeGrad.addColorStop(0.84, 'rgba(110, 74, 42, 0.0)');
    edgeGrad.addColorStop(1.0, 'rgba(130, 88, 50, 0.55)');
  } else {
    edgeGrad.addColorStop(0.0, 'rgba(8, 10, 14, 0.50)');
    edgeGrad.addColorStop(0.1, 'rgba(0, 0, 0, 0.08)');
    edgeGrad.addColorStop(0.5, 'rgba(255, 255, 255, 0.025)');
    edgeGrad.addColorStop(0.9, 'rgba(0, 0, 0, 0.08)');
    edgeGrad.addColorStop(1.0, 'rgba(8, 10, 14, 0.50)');
  }
  ctx.fillStyle = edgeGrad;
  ctx.fillRect(0, 0, 512, 512);

  // Fine mineral asphalt / gravel grain
  const specks = isDirt ? 4800 : 5400;
  for (let i = 0; i < specks; i++) {
    const x = rand() * 512;
    const y = rand() * 512;
    const sz = 1 + rand() * (isDirt ? 3.2 : 2.1);
    const v = rand();
    if (isDirt) {
      ctx.fillStyle = v > 0.62 ? 'rgba(215, 172, 118, 0.28)' : (v > 0.28 ? 'rgba(92, 60, 32, 0.26)' : 'rgba(240, 208, 165, 0.18)');
    } else {
      ctx.fillStyle = v > 0.66 ? 'rgba(220, 230, 245, 0.08)' : (v > 0.30 ? 'rgba(0, 0, 0, 0.16)' : 'rgba(130, 145, 168, 0.05)');
    }
    ctx.fillRect(x, y, sz, sz);
  }

  if (!isDirt) {
    // Organic tar repair cracks
    ctx.strokeStyle = 'rgba(6, 8, 12, 0.42)';
    ctx.lineWidth = 2;
    for (let s = 0; s < 5; s++) {
      let cx = 56 + rand() * 400;
      let cy = rand() * 512;
      ctx.beginPath(); ctx.moveTo(cx, cy);
      for (let step = 0; step < 6; step++) {
        cx += (rand() - 0.5) * 32; cy += 18 + rand() * 26;
        ctx.lineTo(cx, cy);
      }
      ctx.stroke();
    }

    // Tire wear grooves per lane
    ctx.fillStyle = 'rgba(0, 0, 0, 0.16)';
    if (laneCount === 4) {
      [78, 108, 162, 192, 320, 350, 404, 434].forEach((gx) => ctx.fillRect(gx - 8, 0, 16, 512));
    } else {
      [130, 176, 336, 382].forEach((gx) => ctx.fillRect(gx - 12, 0, 24, 512));
    }

    // Subtle gutter drainage grates along edges
    ctx.fillStyle = 'rgba(10, 14, 20, 0.72)';
    for (let y = 32; y < 512; y += 128) {
      ctx.fillRect(4, y, 10, 26);
      ctx.fillRect(498, y, 10, 26);
      ctx.fillStyle = 'rgba(100, 116, 139, 0.35)';
      ctx.fillRect(5, y + 6, 8, 2); ctx.fillRect(5, y + 14, 8, 2);
      ctx.fillRect(499, y + 6, 8, 2); ctx.fillRect(499, y + 14, 8, 2);
      ctx.fillStyle = 'rgba(10, 14, 20, 0.72)';
    }

    // Outer shoulder lines
    ctx.fillStyle = isWet ? 'rgba(226, 232, 240, 0.84)' : 'rgba(241, 245, 249, 0.90)';
    ctx.fillRect(16, 0, 10, 512);
    ctx.fillRect(486, 0, 10, 512);

    if (laneCount === 4) {
      // 4-lane boulevard: inner median edge yellow lines + crisp white lane dashes on each carriageway
      ctx.fillStyle = 'rgba(250, 204, 21, 0.90)';
      ctx.fillRect(222, 0, 6, 512);
      ctx.fillRect(284, 0, 6, 512);
      ctx.fillStyle = 'rgba(248, 250, 252, 0.85)';
      for (let y = 16; y < 512; y += 128) {
        ctx.fillRect(122, y, 7, 68);
        ctx.fillRect(383, y, 7, 68);
      }
    } else {
      // 2-lane center dashed divider
      ctx.fillStyle = 'rgba(248, 250, 252, 0.88)';
      for (let y = 18; y < 512; y += 128) ctx.fillRect(250, y, 12, 70);
      ctx.fillStyle = 'rgba(245, 158, 11, 0.28)';
      ctx.fillRect(243, 0, 3, 512);
      ctx.fillRect(266, 0, 3, 512);
    }
  } else {
    // Rally tire ruts & gravel stones
    ctx.fillStyle = 'rgba(98, 62, 32, 0.42)';
    ctx.fillRect(96, 0, 56, 512);
    ctx.fillRect(360, 0, 56, 512);
    ctx.fillStyle = 'rgba(225, 185, 132, 0.20)';
    ctx.fillRect(216, 0, 80, 512);
    for (let i = 0; i < 180; i++) {
      ctx.fillStyle = rand() > 0.5 ? 'rgba(65, 42, 22, 0.5)' : 'rgba(220, 185, 140, 0.4)';
      ctx.beginPath(); ctx.arc(rand() * 512, rand() * 512, 1.4 + rand() * 2.2, 0, Math.PI * 2); ctx.fill();
    }
  }

  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.ClampToEdgeWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.anisotropy = 2;
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.road[key] = tex;
  return tex;
}

export function makeRoadRoughnessTexture(surface) {
  if (ASSET_TEX_CACHE.rough[surface]) return ASSET_TEX_CACHE.rough[surface];
  const rand = mulberry32(404 + surface.length);
  const c = document.createElement('canvas');
  c.width = 256; c.height = 256;
  const ctx = c.getContext('2d');
  const isWet = surface === 'wet_asphalt';
  ctx.fillStyle = isWet ? '#585858' : (surface === 'dirt' ? '#ececec' : '#c6c6c6');
  ctx.fillRect(0, 0, 256, 256);
  if (isWet) {
    for (let i = 0; i < 28; i++) {
      const rx = rand() * 256, ry = rand() * 256, rad = 12 + rand() * 32;
      const g = ctx.createRadialGradient(rx, ry, 2, rx, ry, rad);
      g.addColorStop(0, 'rgba(14,14,14,0.92)');
      g.addColorStop(0.7, 'rgba(32,32,32,0.45)');
      g.addColorStop(1, 'rgba(92,92,92,0)');
      ctx.fillStyle = g;
      ctx.beginPath(); ctx.arc(rx, ry, rad, 0, Math.PI * 2); ctx.fill();
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.ClampToEdgeWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.rough[surface] = tex;
  return tex;
}

export function makeRoadBumpTexture(surface) {
  if (ASSET_TEX_CACHE.bump[surface]) return ASSET_TEX_CACHE.bump[surface];
  const rand = mulberry32(505 + surface.length);
  const c = document.createElement('canvas');
  c.width = 256; c.height = 256;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#808080'; ctx.fillRect(0, 0, 256, 256);
  const count = surface === 'dirt' ? 2800 : 2200;
  for (let i = 0; i < count; i++) {
    const v = 90 + Math.floor(rand() * 90);
    ctx.fillStyle = `rgb(${v},${v},${v})`;
    const sz = surface === 'dirt' ? 1.5 + rand() * 3.0 : 1 + rand() * 2.0;
    ctx.fillRect(rand() * 256, rand() * 256, sz, sz);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.ClampToEdgeWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.bump[surface] = tex;
  return tex;
}

export function makeShoulderTexture(trackId) {
  if (ASSET_TEX_CACHE.shoulder[trackId]) return ASSET_TEX_CACHE.shoulder[trackId];
  const rand = mulberry32(707 + trackId.length * 13);
  const c = document.createElement('canvas');
  c.width = 256; c.height = 256;
  const ctx = c.getContext('2d');
  const base = trackId === 'desert_rally' ? '#9e7045'
    : (trackId === 'coastal' ? '#c2b082'
      : (trackId === 'city_night' ? '#333d4d' : '#4a4e54'));
  ctx.fillStyle = base; ctx.fillRect(0, 0, 256, 256);
  for (let i = 0; i < 1600; i++) {
    ctx.fillStyle = rand() > 0.55 ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.12)';
    const sz = 1 + rand() * 3.0;
    ctx.fillRect(rand() * 256, rand() * 256, sz, sz);
  }
  if (trackId === 'city_night') {
    ctx.strokeStyle = 'rgba(10,14,22,0.48)'; ctx.lineWidth = 2;
    for (let y = 0; y < 256; y += 64) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(256, y); ctx.stroke(); }
    for (let x = 0; x < 256; x += 64) { ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, 256); ctx.stroke(); }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping; tex.wrapT = THREE.RepeatWrapping;
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.shoulder[trackId] = tex;
  return tex;
}

export function makeTerrainTexture(trackId) {
  if (ASSET_TEX_CACHE.terrain[trackId]) return ASSET_TEX_CACHE.terrain[trackId];
  const rand = mulberry32(909 + trackId.length * 19);
  const c = document.createElement('canvas');
  c.width = 256; c.height = 256;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#cfcfcf'; ctx.fillRect(0, 0, 256, 256);
  if (trackId === 'desert_rally') {
    for (let y = 0; y < 256; y += 8) {
      ctx.strokeStyle = y % 16 === 0 ? 'rgba(255,255,255,0.14)' : 'rgba(0,0,0,0.10)';
      ctx.lineWidth = 2; ctx.beginPath();
      for (let x = 0; x <= 256; x += 16) {
        const wy = y + Math.sin((x / 256) * Math.PI * 2) * 3;
        if (x === 0) ctx.moveTo(x, wy); else ctx.lineTo(x, wy);
      }
      ctx.stroke();
    }
  } else if (trackId === 'city_night') {
    ctx.fillStyle = '#9aa3b2'; ctx.fillRect(0, 0, 256, 256);
    ctx.strokeStyle = 'rgba(25,35,55,0.45)'; ctx.lineWidth = 4;
    for (let k = 0; k < 256; k += 64) {
      ctx.beginPath(); ctx.moveTo(k, 0); ctx.lineTo(k, 256); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(0, k); ctx.lineTo(256, k); ctx.stroke();
    }
  } else {
    for (let i = 0; i < 650; i++) {
      ctx.fillStyle = rand() > 0.45 ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.10)';
      ctx.beginPath(); ctx.arc(rand() * 256, rand() * 256, 4 + rand() * 14, 0, Math.PI * 2); ctx.fill();
    }
  }
  for (let i = 0; i < 1400; i++) {
    ctx.fillStyle = rand() > 0.5 ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.09)';
    ctx.fillRect(rand() * 256, rand() * 256, 2, 2);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping; tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(34, 34);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.terrain[trackId] = tex;
  return tex;
}

export function makeCheckeredTexture() {
  if (ASSET_TEX_CACHE.checkered) return ASSET_TEX_CACHE.checkered;
  const c = document.createElement('canvas');
  c.width = 256; c.height = 64;
  const ctx = c.getContext('2d');
  const sq = 16;
  for (let y = 0; y < 64; y += sq) {
    for (let x = 0; x < 256; x += sq) {
      ctx.fillStyle = ((x / sq + y / sq) % 2 === 0) ? '#f8fafc' : '#0f172a';
      ctx.fillRect(x, y, sq, sq);
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.checkered = tex;
  return tex;
}

export function makeChevronTexture() {
  if (ASSET_TEX_CACHE.chevron) return ASSET_TEX_CACHE.chevron;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 64;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#0f172a'; ctx.fillRect(0, 0, 128, 64);
  ctx.fillStyle = '#fbbf24';
  for (let x = -16; x < 140; x += 44) {
    ctx.beginPath();
    ctx.moveTo(x, 0); ctx.lineTo(x + 22, 0); ctx.lineTo(x + 42, 32);
    ctx.lineTo(x + 22, 64); ctx.lineTo(x, 64); ctx.lineTo(x + 20, 32);
    ctx.closePath(); ctx.fill();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.chevron = tex;
  return tex;
}

/**
 * Persian road signs (speed limit, sharp turn warning, city/route direction board).
 */
export function makePersianRoadSignTexture(kind, trackId) {
  const key = `${kind}_${trackId}`;
  if (ASSET_TEX_CACHE.sign[key]) return ASSET_TEX_CACHE.sign[key];
  const c = document.createElement('canvas');
  c.width = 256; c.height = 128;
  const ctx = c.getContext('2d');
  if (kind === 'speed') {
    ctx.fillStyle = '#0f172a'; ctx.fillRect(0, 0, 256, 128);
    ctx.fillStyle = '#f8fafc';
    ctx.beginPath(); ctx.arc(128, 64, 54, 0, Math.PI * 2); ctx.fill();
    ctx.strokeStyle = '#dc2626'; ctx.lineWidth = 14;
    ctx.beginPath(); ctx.arc(128, 64, 48, 0, Math.PI * 2); ctx.stroke();
    ctx.fillStyle = '#0f172a'; ctx.font = 'bold 46px sans-serif';
    ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText(trackId === 'city_night' ? '90' : (trackId === 'desert_rally' ? '80' : '110'), 128, 68);
  } else if (kind === 'turn') {
    ctx.fillStyle = '#f59e0b'; ctx.fillRect(0, 0, 256, 128);
    ctx.strokeStyle = '#0f172a'; ctx.lineWidth = 10; ctx.strokeRect(6, 6, 244, 116);
    ctx.fillStyle = '#0f172a'; ctx.font = 'bold 34px sans-serif';
    ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText('پیچ خطرناک', 128, 64);
  } else {
    ctx.fillStyle = '#0f4c3a'; ctx.fillRect(0, 0, 256, 128);
    ctx.strokeStyle = '#f8fafc'; ctx.lineWidth = 7; ctx.strokeRect(6, 6, 244, 116);
    ctx.fillStyle = '#f8fafc'; ctx.font = 'bold 30px sans-serif';
    ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    const lbl = trackId === 'mountain' ? 'گردنه البرز ↑'
      : (trackId === 'coastal' ? 'بندر خلیج ↑'
        : (trackId === 'city_night' ? 'بلوار ولیعصر ↑' : 'کلوت‌های لوت ↑'));
    ctx.fillText(lbl, 128, 64);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.sign[key] = tex;
  return tex;
}

/**
 * Glowing Persian shopfront signs for city_night street-level stores.
 */
export function getPersianShopSignTextures() {
  if (ASSET_TEX_CACHE.shopSign.length > 0) return ASSET_TEX_CACHE.shopSign;
  const labels = [
    { text: 'کافه تهران', bg: '#1e1b4b', fg: '#fde68a', bd: '#a855f7' },
    { text: 'سوپرمارکت', bg: '#052e16', fg: '#bbf7d0', bd: '#22c55e' },
    { text: 'تعمیرگاه ۲۴h', bg: '#450a0a', fg: '#fecaca', bd: '#f97316' },
    { text: 'رستوران پارک', bg: '#0c4a6e', fg: '#e0f2fe', bd: '#38bdf8' }
  ];
  ASSET_TEX_CACHE.shopSign = labels.map((l) => {
    const c = document.createElement('canvas');
    c.width = 256; c.height = 64;
    const ctx = c.getContext('2d');
    ctx.fillStyle = l.bg; ctx.fillRect(0, 0, 256, 64);
    ctx.strokeStyle = l.bd; ctx.lineWidth = 6; ctx.strokeRect(4, 4, 248, 56);
    ctx.fillStyle = l.fg; ctx.font = 'bold 30px sans-serif';
    ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText(l.text, 128, 34);
    const tex = new THREE.CanvasTexture(c);
    tex.userData = { cached: true };
    return tex;
  });
  return ASSET_TEX_CACHE.shopSign;
}

/**
 * Tileable per-floor architectural facade texture (1 tile = 1 floor tall x 2 window bays wide).
 * Used with real-world meter-scaled UVs so windows NEVER stretch on any building!
 */
export function makeArchitecturalFacadeTexture(styleKey) {
  if (ASSET_TEX_CACHE.facade[styleKey]) return ASSET_TEX_CACHE.facade[styleKey];
  const rand = mulberry32(styleKey.length * 911 + 29);
  const c = document.createElement('canvas');
  c.width = 128; c.height = 128;
  const ctx = c.getContext('2d');
  const isGlass = styleKey === 'glass';
  const isHouse = styleKey === 'house';

  if (isGlass) {
    ctx.fillStyle = '#0f1b2e'; ctx.fillRect(0, 0, 128, 128);
    // Floor spandrel beam
    ctx.fillStyle = '#1e293b'; ctx.fillRect(0, 0, 128, 18); ctx.fillRect(0, 114, 128, 14);
    // 2 curtain wall panes
    for (let i = 0; i < 2; i++) {
      const px = i * 64 + 6;
      const lit = rand() > 0.38;
      ctx.fillStyle = lit ? (rand() > 0.5 ? '#bae6fd' : '#fde68a') : '#15253d';
      ctx.fillRect(px, 22, 52, 86);
      ctx.strokeStyle = '#334155'; ctx.lineWidth = 3;
      ctx.strokeRect(px, 22, 52, 86);
    }
  } else if (isHouse) {
    // Warm Persian plaster/brick facade
    ctx.fillStyle = '#d4c3a3'; ctx.fillRect(0, 0, 128, 128);
    for (let i = 0; i < 220; i++) {
      ctx.fillStyle = rand() > 0.5 ? 'rgba(255,255,255,0.08)' : 'rgba(90,65,40,0.08)';
      ctx.fillRect(rand() * 128, rand() * 128, 3, 2);
    }
    ctx.fillStyle = '#9e8b70'; ctx.fillRect(0, 116, 128, 12);
    [16, 76].forEach((wx) => {
      ctx.fillStyle = '#3f2e22'; ctx.fillRect(wx - 2, 26, 40, 56);
      ctx.fillStyle = rand() > 0.45 ? '#fde68a' : '#26384a'; ctx.fillRect(wx + 2, 30, 32, 48);
      ctx.fillStyle = '#574334'; ctx.fillRect(wx + 17, 30, 3, 48);
      ctx.fillStyle = '#8b7355'; ctx.fillRect(wx - 5, 82, 46, 6);
    });
  } else {
    // Urban concrete/stone apartment facade with lit windows & balcony shadow
    ctx.fillStyle = styleKey === 'warm' ? '#2c2528' : '#1b2434';
    ctx.fillRect(0, 0, 128, 128);
    ctx.fillStyle = styleKey === 'warm' ? '#3d3336' : '#283447';
    ctx.fillRect(0, 0, 128, 12); ctx.fillRect(0, 112, 128, 16);
    [12, 72].forEach((wx) => {
      const lit = rand() > 0.32;
      ctx.fillStyle = '#0f172a'; ctx.fillRect(wx - 3, 24, 50, 68);
      ctx.fillStyle = lit ? (rand() > 0.72 ? '#7dd3fc' : '#fcd34d') : '#152033';
      ctx.fillRect(wx, 27, 44, 62);
      // Window divider mullions
      ctx.fillStyle = '#1e293b';
      ctx.fillRect(wx + 20, 27, 4, 62);
      ctx.fillRect(wx, 56, 44, 4);
      // Subtle balcony slab
      ctx.fillStyle = '#334155'; ctx.fillRect(wx - 6, 89, 56, 7);
    });
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping; tex.wrapT = THREE.RepeatWrapping;
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.facade[styleKey] = tex;
  return tex;
}

/**
 * Alpha-textured evergreen pine branch card (replaces flat solid cones).
 */
export function makePineCardTexture() {
  if (ASSET_TEX_CACHE.pineCard) return ASSET_TEX_CACHE.pineCard;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 128;
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 128, 128);
  const rand = mulberry32(414);
  // Central trunk hint
  ctx.fillStyle = '#3e2723';
  ctx.fillRect(60, 88, 8, 38);
  // Layered evergreen needle tiers
  const tiers = [
    { y: 10, w: 18 }, { y: 24, w: 30 }, { y: 40, w: 42 },
    { y: 58, w: 52 }, { y: 76, w: 58 }
  ];
  tiers.forEach((t, ti) => {
    ctx.fillStyle = ti < 2 ? '#2e6f3d' : (ti < 4 ? '#225930' : '#184424');
    ctx.beginPath();
    ctx.moveTo(64, t.y - 6);
    ctx.lineTo(64 - t.w, t.y + 26);
    ctx.lineTo(64 - t.w * 0.4, t.y + 21);
    ctx.lineTo(64, t.y + 30);
    ctx.lineTo(64 + t.w * 0.4, t.y + 21);
    ctx.lineTo(64 + t.w, t.y + 26);
    ctx.closePath(); ctx.fill();
  });
  for (let i = 0; i < 65; i++) {
    const px = 22 + rand() * 84, py = 18 + rand() * 78;
    ctx.fillStyle = rand() > 0.5 ? 'rgba(134, 239, 172, 0.22)' : 'rgba(5, 46, 22, 0.35)';
    ctx.fillRect(px, py, 3, 5);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.pineCard = tex;
  return tex;
}

/**
 * Alpha-textured palm frond card for Gulf coast track.
 */
export function makePalmCardTexture() {
  if (ASSET_TEX_CACHE.palmCard) return ASSET_TEX_CACHE.palmCard;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 128;
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 128, 128);
  const cx = 64, cy = 44;
  for (let i = 0; i < 9; i++) {
    const ang = -Math.PI * 0.92 + (i / 8) * Math.PI * 1.84;
    const ex = cx + Math.cos(ang) * 58;
    const ey = cy + Math.sin(ang) * 44 + 28;
    ctx.strokeStyle = i % 2 === 0 ? '#2f855a' : '#276749';
    ctx.lineWidth = 7; ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(cx, cy);
    ctx.quadraticCurveTo(cx + Math.cos(ang) * 34, cy + Math.sin(ang) * 20 - 12, ex, ey);
    ctx.stroke();
    ctx.strokeStyle = '#68d391'; ctx.lineWidth = 2;
    ctx.stroke();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.palmCard = tex;
  return tex;
}

/**
 * Alpha-textured grass tuft card for roadside verges.
 */
export function makeGrassCardTexture() {
  if (ASSET_TEX_CACHE.grassCard) return ASSET_TEX_CACHE.grassCard;
  const c = document.createElement('canvas');
  c.width = 64; c.height = 64;
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 64, 64);
  for (let i = 0; i < 9; i++) {
    const bx = 10 + i * 5.5;
    const tx = bx + (i - 4) * 3.2;
    const ty = 10 + Math.abs(i - 4) * 4.5;
    ctx.strokeStyle = i % 2 === 0 ? '#4f7f38' : '#659845';
    ctx.lineWidth = 4; ctx.lineCap = 'round';
    ctx.beginPath(); ctx.moveTo(bx, 62); ctx.quadraticCurveTo(bx, 34, tx, ty); ctx.stroke();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ASSET_TEX_CACHE.grassCard = tex;
  return tex;
}

/**
 * Helper: sets UV repeat on a BoxGeometry's faces based on real-world meter dimensions
 * so 1 texture repeat = 7m wide x 2 floors tall (zero stretching!).
 */
export function applyRealWorldBoxUVs(geo, widthM, heightM, depthM, metersPerU = 7.0, metersPerV = 3.4) {
  const uv = geo.attributes.uv;
  const faceDims = [
    [depthM, heightM], // +X
    [depthM, heightM], // -X
    [widthM, depthM],  // +Y
    [widthM, depthM],  // -Y
    [widthM, heightM], // +Z
    [widthM, heightM]  // -Z
  ];
  for (let f = 0; f < 6; f++) {
    const ru = Math.max(1, Math.round(faceDims[f][0] / metersPerU));
    const rv = Math.max(1, Math.round(faceDims[f][1] / metersPerV));
    const base = f * 4;
    uv.setXY(base + 0, 0, rv);
    uv.setXY(base + 1, ru, rv);
    uv.setXY(base + 2, 0, 0);
    uv.setXY(base + 3, ru, 0);
  }
  uv.needsUpdate = true;
}

/**
 * Builds a crossed 2-plane alpha-card tree geometry (4 tris total per crown, rich silhouette!).
 */
export function buildCrossedCardGeometry(width, height, yCenter) {
  const hw = width * 0.5;
  const hh = height * 0.5;
  const positions = new Float32Array([
    -hw, yCenter - hh, 0,  hw, yCenter - hh, 0,  hw, yCenter + hh, 0,  -hw, yCenter + hh, 0,
     0, yCenter - hh, -hw,  0, yCenter - hh, hw,  0, yCenter + hh, hw,   0, yCenter + hh, -hw
  ]);
  const uvs = new Float32Array([
    0, 0, 1, 0, 1, 1, 0, 1,
    0, 0, 1, 0, 1, 1, 0, 1
  ]);
  const indices = [0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7];
  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
  geo.setAttribute('uv', new THREE.BufferAttribute(uvs, 2));
  geo.setIndex(indices);
  geo.computeVertexNormals();
  return geo;
}

/**
 * Builds a distant Milad-inspired Tehran communication tower silhouette landmark.
 */
export function buildTehranTowerLandmark() {
  const g = new THREE.Group();
  const concreteMat = new THREE.MeshStandardMaterial({ color: 0x334155, roughness: 0.72, metalness: 0.25 });
  const glowMat = new THREE.MeshBasicMaterial({ color: 0x38bdf8 });
  const beaconMat = new THREE.MeshBasicMaterial({ color: 0xf43f5e });

  const base = new THREE.Mesh(new THREE.CylinderGeometry(8, 16, 42, 8), concreteMat);
  base.position.y = 21; g.add(base);
  const shaft = new THREE.Mesh(new THREE.CylinderGeometry(5.5, 8, 128, 8), concreteMat);
  shaft.position.y = 104; g.add(shaft);
  const headLow = new THREE.Mesh(new THREE.CylinderGeometry(16, 7, 14, 12), concreteMat);
  headLow.position.y = 162; g.add(headLow);
  const headMid = new THREE.Mesh(new THREE.CylinderGeometry(17.5, 16, 16, 12), concreteMat);
  headMid.position.y = 177; g.add(headMid);
  const glowBand = new THREE.Mesh(new THREE.CylinderGeometry(18.0, 18.0, 3.2, 12), glowMat);
  glowBand.position.y = 176; g.add(glowBand);
  const headTop = new THREE.Mesh(new THREE.CylinderGeometry(4.5, 15, 18, 12), concreteMat);
  headTop.position.y = 194; g.add(headTop);
  const spire = new THREE.Mesh(new THREE.CylinderGeometry(0.6, 2.2, 58, 6), concreteMat);
  spire.position.y = 230; g.add(spire);
  const beacon = new THREE.Mesh(new THREE.SphereGeometry(2.2, 8, 8), beaconMat);
  beacon.position.y = 260; g.add(beacon);
  return g;
}

/**
 * Builds a modular Persian city building group (uses real-world tiled facade UVs, roof parapet, water tank, AC units & optional shopfront).
 */
export function buildModularBuildingMesh(b, sharedMats, shopSignTexs) {
  const g = new THREE.Group();
  g.position.set(b.x, b.y, b.z);
  g.rotation.y = b.yaw;

  const isTower = b.type === 'tower' || b.type === 'office_tall';
  const bodyGeo = new THREE.BoxGeometry(b.w, b.h, b.d);
  applyRealWorldBoxUVs(bodyGeo, b.w, b.h, b.d, 6.8, 3.4);
  const facadeMat = isTower ? sharedMats.glass : (b.wallIdx % 2 === 0 ? sharedMats.aptDark : sharedMats.aptWarm);
  const body = new THREE.Mesh(bodyGeo, facadeMat);
  body.position.y = b.h * 0.5;
  g.add(body);

  // Roof parapet cap
  const parapet = new THREE.Mesh(new THREE.BoxGeometry(b.w + 0.5, 0.75, b.d + 0.5), sharedMats.concreteDark);
  parapet.position.y = b.h + 0.25;
  g.add(parapet);

  // Rooftop AC unit & water tank (believable architectural silhouette)
  const ac = new THREE.Mesh(new THREE.BoxGeometry(2.2, 1.3, 1.8), sharedMats.roofMetal);
  ac.position.set(-b.w * 0.22, b.h + 1.0, 0);
  g.add(ac);
  const tank = new THREE.Mesh(new THREE.CylinderGeometry(0.95, 0.95, 2.0, 8), sharedMats.waterTank);
  tank.position.set(b.w * 0.22, b.h + 1.25, -b.d * 0.14);
  g.add(tank);

  // Glowing crown rim on tall towers
  if (isTower) {
    const rimColors = [0x22d3ee, 0xa855f7, 0xf59e0b, 0xf43f5e];
    const rimMat = sharedMats.neonRim[b.accentIdx % rimColors.length];
    const crown = new THREE.Mesh(new THREE.BoxGeometry(b.w + 0.35, 0.85, b.d + 0.35), rimMat);
    crown.position.y = b.h - 0.6;
    g.add(crown);
  } else {
    // Street-level shopfront awning & glowing Persian sign on road-facing side
    const awning = new THREE.Mesh(new THREE.BoxGeometry(b.w * 0.78, 0.28, 1.6), sharedMats.awning[b.accentIdx % 3]);
    awning.position.set(0, 3.3, b.d * 0.5 + 0.75);
    g.add(awning);
    const signTex = shopSignTexs[b.signIdx % shopSignTexs.length];
    const sign = new THREE.Mesh(new THREE.PlaneGeometry(Math.min(6.4, b.w * 0.65), 1.45), new THREE.MeshBasicMaterial({ map: signTex }));
    sign.position.set(0, 4.25, b.d * 0.5 + 0.18);
    g.add(sign);
  }
  return g;
}

/**
 * Lightweight civilian traffic mesh (sedan / SUV / van) with glowing headlights & taillights.
 */
export function createTrafficCarMesh(trafficCar) {
  const g = new THREE.Group();
  const { length: l, width: w, height: h, id } = trafficCar.type;
  const bodyMat = new THREE.MeshStandardMaterial({ color: trafficCar.color, roughness: 0.34, metalness: 0.55 });
  const glassMat = new THREE.MeshStandardMaterial({ color: 0x0b1628, roughness: 0.1, metalness: 0.85 });
  const wheelMat = new THREE.MeshBasicMaterial({ color: 0x111827 });

  const lowerH = id === 'van' ? h * 0.72 : h * 0.48;
  const lower = new THREE.Mesh(new THREE.BoxGeometry(w, lowerH, l), bodyMat);
  lower.position.y = 0.28 + lowerH * 0.5;
  g.add(lower);

  if (id !== 'van') {
    const cabLen = id === 'suv' ? l * 0.64 : l * 0.48;
    const cab = new THREE.Mesh(new THREE.BoxGeometry(w * 0.86, h * 0.42, cabLen), glassMat);
    cab.position.set(0, 0.28 + lowerH + h * 0.18, id === 'suv' ? l * 0.08 : l * 0.04);
    g.add(cab);
  } else {
    const wind = new THREE.Mesh(new THREE.BoxGeometry(w * 0.86, h * 0.28, 0.12), glassMat);
    wind.position.set(0, h * 0.72, -l * 0.5 + 0.04);
    g.add(wind);
  }

  const wGeo = new THREE.CylinderGeometry(0.32, 0.32, 0.24, 8);
  wGeo.rotateZ(Math.PI / 2);
  [[-w * 0.48, -l * 0.31], [w * 0.48, -l * 0.31], [-w * 0.48, l * 0.31], [w * 0.48, l * 0.31]].forEach(([wx, wz]) => {
    const wh = new THREE.Mesh(wGeo, wheelMat);
    wh.position.set(wx, 0.32, wz);
    g.add(wh);
  });

  const hlMat = new THREE.MeshBasicMaterial({ color: 0xfff3c4 });
  const tlMat = new THREE.MeshBasicMaterial({ color: 0xef4444 });
  [-w * 0.34, w * 0.34].forEach((lx) => {
    const hl = new THREE.Mesh(new THREE.BoxGeometry(0.32, 0.14, 0.08), hlMat);
    hl.position.set(lx, 0.62, -l * 0.5 - 0.02); g.add(hl);
    const tl = new THREE.Mesh(new THREE.BoxGeometry(0.34, 0.14, 0.08), tlMat);
    tl.position.set(lx, 0.64, l * 0.5 + 0.02); g.add(tl);
  });

  g.rotation.order = 'YXZ';
  return g;
}

/**
 * Lightweight translucent cyan Ghost Car mesh for Time Trial best-lap replay.
 */
export function createGhostCarMesh(car) {
  const g = new THREE.Group();
  const mat = new THREE.MeshBasicMaterial({
    color: 0x22d3ee, transparent: true, opacity: 0.32, depthWrite: false, wireframe: false
  });
  const body = new THREE.Mesh(new THREE.BoxGeometry(car.width, car.height * 0.48, car.length), mat);
  body.position.y = car.groundClearance + car.height * 0.28;
  g.add(body);
  const cab = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.76, car.height * 0.34, car.length * 0.44), mat);
  cab.position.set(0, car.groundClearance + car.height * 0.66, 0.1);
  g.add(cab);
  g.rotation.order = 'YXZ';
  return g;
}
