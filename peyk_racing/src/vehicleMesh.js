/**
 * PEYK RACING — High-Craft Console-Grade 3D Vehicle Builder
 *
 * Key visual upgrades:
 *  - Sculpted 3D multi-station lofted bodywork with smooth tumblehome & widebody flares
 *  - Glossy automotive metallic clearcoat paint with strong softbox environment reflections
 *  - Soft radial contact shadow texture (replaces flat black rectangle!)
 *  - Hollow dark-bore titanium/chrome exhaust tips + multi-layer Nitro plasma cones + gear-shift backfire pop flashes
 *  - Cinematic headlight/taillight additive glow blooms + lightweight ground headlight beam cone mesh
 *  - Detailed cabin interior (bucket seats, driver helmet, digital cluster, steering wheel) + PEYK rear plate
 *  - Hot brake rotor ember glow under heavy braking
 *  - Pinpoint world-space exhaust & rear-wheel anchors for real volumetric smoke/dust/spray
 *
 * Coordinate convention: car faces -Z at local yaw = 0, +Y is up.
 */
import * as THREE from '../libs/three.module.js';

const TEX_CACHE = {
  carbon: null,
  tire: null,
  rotor: null,
  blobShadow: null,
  glowSprite: null,
  beamCone: null,
  plate: null
};

function getCarbonTexture() {
  if (TEX_CACHE.carbon) return TEX_CACHE.carbon;
  const c = document.createElement('canvas');
  c.width = 64; c.height = 64;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#141820';
  ctx.fillRect(0, 0, 64, 64);
  for (let y = 0; y < 64; y += 8) {
    for (let x = 0; x < 64; x += 8) {
      const alt = ((x + y) / 8) % 2 === 0;
      ctx.fillStyle = alt ? '#262d3a' : '#0f131a';
      ctx.fillRect(x, y, 4, 8);
      ctx.fillStyle = alt ? '#1b222d' : '#2e3646';
      ctx.fillRect(x + 4, y, 4, 8);
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping; tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(4, 4);
  tex.userData = { cached: true };
  TEX_CACHE.carbon = tex;
  return tex;
}

function getTireTreadTexture() {
  if (TEX_CACHE.tire) return TEX_CACHE.tire;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 64;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#15171c';
  ctx.fillRect(0, 0, 128, 64);
  ctx.fillStyle = '#090a0d';
  [14, 28, 36, 50].forEach((y) => ctx.fillRect(0, y, 128, 3));
  ctx.strokeStyle = '#0b0c10'; ctx.lineWidth = 2;
  for (let x = 0; x < 128; x += 12) {
    ctx.beginPath();
    ctx.moveTo(x, 0); ctx.lineTo(x + 8, 28);
    ctx.moveTo(x + 4, 64); ctx.lineTo(x + 12, 36);
    ctx.stroke();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping; tex.wrapT = THREE.ClampToEdgeWrapping;
  tex.repeat.set(4, 1);
  tex.userData = { cached: true };
  TEX_CACHE.tire = tex;
  return tex;
}

function getRotorTexture() {
  if (TEX_CACHE.rotor) return TEX_CACHE.rotor;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 128;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#94a3b8';
  ctx.fillRect(0, 0, 128, 128);
  const g = ctx.createRadialGradient(64, 64, 16, 64, 64, 62);
  g.addColorStop(0, '#334155');
  g.addColorStop(0.32, '#475569');
  g.addColorStop(0.38, '#cbd5e1');
  g.addColorStop(0.95, '#94a3b8');
  g.addColorStop(1, '#475569');
  ctx.fillStyle = g;
  ctx.beginPath(); ctx.arc(64, 64, 62, 0, Math.PI * 2); ctx.fill();
  ctx.fillStyle = '#1e293b';
  for (let i = 0; i < 12; i++) {
    const a = (i / 12) * Math.PI * 2;
    [34, 46, 54].forEach((r, k) => {
      const aa = a + k * 0.14;
      ctx.beginPath(); ctx.arc(64 + Math.cos(aa) * r, 64 + Math.sin(aa) * r, 2.2, 0, Math.PI * 2); ctx.fill();
    });
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  TEX_CACHE.rotor = tex;
  return tex;
}

function getBlobShadowTexture() {
  if (TEX_CACHE.blobShadow) return TEX_CACHE.blobShadow;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 256;
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 128, 256);
  ctx.save();
  ctx.translate(64, 128);
  ctx.scale(0.86, 1.0);
  const g = ctx.createRadialGradient(0, 0, 18, 0, 0, 118);
  g.addColorStop(0.0, 'rgba(0,0,0,0.88)');
  g.addColorStop(0.55, 'rgba(0,0,0,0.62)');
  g.addColorStop(0.82, 'rgba(0,0,0,0.22)');
  g.addColorStop(1.0, 'rgba(0,0,0,0.0)');
  ctx.fillStyle = g;
  ctx.beginPath(); ctx.arc(0, 0, 118, 0, Math.PI * 2); ctx.fill();
  ctx.restore();
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  TEX_CACHE.blobShadow = tex;
  return tex;
}

function getGlowSpriteTexture() {
  if (TEX_CACHE.glowSprite) return TEX_CACHE.glowSprite;
  const c = document.createElement('canvas');
  c.width = 96; c.height = 96;
  const ctx = c.getContext('2d');
  const g = ctx.createRadialGradient(48, 48, 1, 48, 48, 46);
  g.addColorStop(0.0, 'rgba(255,255,255,1.0)');
  g.addColorStop(0.24, 'rgba(255,255,255,0.72)');
  g.addColorStop(0.58, 'rgba(255,255,255,0.18)');
  g.addColorStop(1.0, 'rgba(255,255,255,0.0)');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, 96, 96);
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  TEX_CACHE.glowSprite = tex;
  return tex;
}

function getBeamConeTexture() {
  if (TEX_CACHE.beamCone) return TEX_CACHE.beamCone;
  const c = document.createElement('canvas');
  c.width = 128; c.height = 256;
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 128, 256);
  const g = ctx.createLinearGradient(0, 256, 0, 0);
  g.addColorStop(0.0, 'rgba(255,248,220,0.44)');
  g.addColorStop(0.35, 'rgba(255,246,210,0.18)');
  g.addColorStop(1.0, 'rgba(255,246,210,0.0)');
  ctx.fillStyle = g;
  ctx.beginPath();
  ctx.moveTo(46, 256);
  ctx.lineTo(82, 256);
  ctx.lineTo(126, 0);
  ctx.lineTo(2, 0);
  ctx.closePath();
  ctx.fill();
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  TEX_CACHE.beamCone = tex;
  return tex;
}

function getLicensePlateTexture() {
  if (TEX_CACHE.plate) return TEX_CACHE.plate;
  const c = document.createElement('canvas');
  c.width = 160; c.height = 48;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#f8fafc';
  ctx.fillRect(0, 0, 160, 48);
  ctx.fillStyle = '#0284c7';
  ctx.fillRect(0, 0, 26, 48);
  ctx.strokeStyle = '#0f172a'; ctx.lineWidth = 4;
  ctx.strokeRect(2, 2, 156, 44);
  ctx.fillStyle = '#0f172a';
  ctx.font = 'bold 26px sans-serif';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('PEYK-R', 92, 25);
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  TEX_CACHE.plate = tex;
  return tex;
}

function buildLoftedShell(stations, length, width, yBase, heightSpan) {
  const ringPts = 12;
  const sCount = stations.length;
  const positions = [];
  const uvs = [];
  const indices = [];

  for (let i = 0; i < sCount; i++) {
    const st = stations[i];
    const z = (0.5 - st.zNorm) * length;
    const yb = yBase + st.yBot * heightSpan;
    const ym = yBase + st.yBelt * heightSpan;
    const yt = yBase + st.yDeck * heightSpan;
    const wb = st.wBot * width * 0.5;
    const wm = st.wBelt * width * 0.5;
    const wt = st.wDeck * width * 0.5;
    const cr = (st.crown ?? 0.04) * heightSpan;
    const lowMidY = yb + (ym - yb) * 0.45;
    const lowMidW = wb + (wm - wb) * 0.85;
    const shoulderY = ym + (yt - ym) * 0.62;
    const shoulderW = wm + (wt - wm) * 0.42;

    const loop = [
      [0, yt + cr],
      [wt * 0.72, yt + cr * 0.35],
      [shoulderW, shoulderY],
      [wm, ym],
      [lowMidW, lowMidY],
      [wb, yb],
      [0, yb],
      [-wb, yb],
      [-lowMidW, lowMidY],
      [-wm, ym],
      [-shoulderW, shoulderY],
      [-wt * 0.72, yt + cr * 0.35]
    ];
    const v = st.zNorm;
    for (let j = 0; j < ringPts; j++) {
      positions.push(loop[j][0], loop[j][1], z);
      uvs.push(j / ringPts, v);
    }
  }

  for (let i = 0; i < sCount - 1; i++) {
    const rowA = i * ringPts;
    const rowB = (i + 1) * ringPts;
    for (let j = 0; j < ringPts; j++) {
      const jn = (j + 1) % ringPts;
      indices.push(rowA + j, rowA + jn, rowB + j, rowA + jn, rowB + jn, rowB + j);
    }
  }

  const rearCenterIdx = positions.length / 3;
  const r0 = stations[0];
  positions.push(0, yBase + (r0.yBot + r0.yDeck) * 0.5 * heightSpan, (0.5 - r0.zNorm) * length);
  uvs.push(0.5, 0);
  for (let j = 0; j < ringPts; j++) {
    indices.push(rearCenterIdx, (j + 1) % ringPts, j);
  }

  const frontCenterIdx = positions.length / 3;
  const rN = stations[sCount - 1];
  const lastRow = (sCount - 1) * ringPts;
  positions.push(0, yBase + (rN.yBot + rN.yDeck) * 0.5 * heightSpan, (0.5 - rN.zNorm) * length);
  uvs.push(0.5, 1);
  for (let j = 0; j < ringPts; j++) {
    indices.push(frontCenterIdx, lastRow + j, lastRow + (j + 1) % ringPts);
  }

  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3));
  geo.setAttribute('uv', new THREE.Float32BufferAttribute(uvs, 2));
  geo.setIndex(indices);
  geo.computeVertexNormals();
  return geo;
}

function getCarLoftProfiles(car) {
  switch (car.silhouette) {
    case 'hypercar':
      return {
        body: [
          { zNorm: 0.00, yBot: 0.14, yBelt: 0.34, yDeck: 0.44, wBot: 0.72, wBelt: 0.88, wDeck: 0.68, crown: 0.02 },
          { zNorm: 0.08, yBot: 0.06, yBelt: 0.38, yDeck: 0.49, wBot: 0.90, wBelt: 1.04, wDeck: 0.80, crown: 0.03 },
          { zNorm: 0.24, yBot: 0.04, yBelt: 0.42, yDeck: 0.52, wBot: 0.94, wBelt: 1.05, wDeck: 0.82, crown: 0.04 },
          { zNorm: 0.45, yBot: 0.04, yBelt: 0.36, yDeck: 0.46, wBot: 0.86, wBelt: 0.93, wDeck: 0.74, crown: 0.03 },
          { zNorm: 0.68, yBot: 0.04, yBelt: 0.38, yDeck: 0.45, wBot: 0.92, wBelt: 1.02, wDeck: 0.78, crown: 0.02 },
          { zNorm: 0.86, yBot: 0.05, yBelt: 0.28, yDeck: 0.33, wBot: 0.90, wBelt: 0.96, wDeck: 0.74, crown: 0.02 },
          { zNorm: 0.97, yBot: 0.08, yBelt: 0.20, yDeck: 0.24, wBot: 0.78, wBelt: 0.84, wDeck: 0.64, crown: 0.02 },
          { zNorm: 1.00, yBot: 0.11, yBelt: 0.16, yDeck: 0.19, wBot: 0.58, wBelt: 0.64, wDeck: 0.50, crown: 0.01 }
        ],
        cabin: [
          { zNorm: 0.16, yBot: 0.46, yBelt: 0.58, yDeck: 0.62, wBot: 0.64, wBelt: 0.54, wDeck: 0.42, crown: 0.03 },
          { zNorm: 0.34, yBot: 0.46, yBelt: 0.82, yDeck: 0.96, wBot: 0.74, wBelt: 0.62, wDeck: 0.48, crown: 0.05 },
          { zNorm: 0.54, yBot: 0.44, yBelt: 0.82, yDeck: 0.95, wBot: 0.75, wBelt: 0.63, wDeck: 0.48, crown: 0.05 },
          { zNorm: 0.73, yBot: 0.40, yBelt: 0.47, yDeck: 0.49, wBot: 0.72, wBelt: 0.62, wDeck: 0.52, crown: 0.02 }
        ]
      };
    case 'supercar':
      return {
        body: [
          { zNorm: 0.00, yBot: 0.12, yBelt: 0.34, yDeck: 0.45, wBot: 0.76, wBelt: 0.90, wDeck: 0.72, crown: 0.02 },
          { zNorm: 0.10, yBot: 0.05, yBelt: 0.40, yDeck: 0.51, wBot: 0.92, wBelt: 1.03, wDeck: 0.82, crown: 0.03 },
          { zNorm: 0.28, yBot: 0.04, yBelt: 0.43, yDeck: 0.53, wBot: 0.94, wBelt: 1.03, wDeck: 0.82, crown: 0.04 },
          { zNorm: 0.50, yBot: 0.04, yBelt: 0.39, yDeck: 0.48, wBot: 0.88, wBelt: 0.95, wDeck: 0.78, crown: 0.03 },
          { zNorm: 0.70, yBot: 0.05, yBelt: 0.39, yDeck: 0.46, wBot: 0.92, wBelt: 1.00, wDeck: 0.80, crown: 0.03 },
          { zNorm: 0.88, yBot: 0.06, yBelt: 0.30, yDeck: 0.35, wBot: 0.88, wBelt: 0.94, wDeck: 0.74, crown: 0.02 },
          { zNorm: 0.98, yBot: 0.09, yBelt: 0.21, yDeck: 0.25, wBot: 0.74, wBelt: 0.80, wDeck: 0.62, crown: 0.02 },
          { zNorm: 1.00, yBot: 0.12, yBelt: 0.17, yDeck: 0.20, wBot: 0.60, wBelt: 0.65, wDeck: 0.52, crown: 0.01 }
        ],
        cabin: [
          { zNorm: 0.18, yBot: 0.46, yBelt: 0.60, yDeck: 0.64, wBot: 0.66, wBelt: 0.56, wDeck: 0.44, crown: 0.03 },
          { zNorm: 0.35, yBot: 0.46, yBelt: 0.84, yDeck: 0.97, wBot: 0.76, wBelt: 0.64, wDeck: 0.50, crown: 0.05 },
          { zNorm: 0.53, yBot: 0.45, yBelt: 0.83, yDeck: 0.96, wBot: 0.76, wBelt: 0.65, wDeck: 0.50, crown: 0.04 },
          { zNorm: 0.71, yBot: 0.42, yBelt: 0.49, yDeck: 0.51, wBot: 0.74, wBelt: 0.64, wDeck: 0.56, crown: 0.02 }
        ]
      };
    case 'ev_hyper':
      return {
        body: [
          { zNorm: 0.00, yBot: 0.10, yBelt: 0.35, yDeck: 0.46, wBot: 0.78, wBelt: 0.92, wDeck: 0.76, crown: 0.02 },
          { zNorm: 0.12, yBot: 0.04, yBelt: 0.44, yDeck: 0.53, wBot: 0.94, wBelt: 1.02, wDeck: 0.84, crown: 0.03 },
          { zNorm: 0.32, yBot: 0.04, yBelt: 0.46, yDeck: 0.54, wBot: 0.95, wBelt: 1.02, wDeck: 0.84, crown: 0.03 },
          { zNorm: 0.56, yBot: 0.04, yBelt: 0.44, yDeck: 0.51, wBot: 0.93, wBelt: 0.99, wDeck: 0.82, crown: 0.03 },
          { zNorm: 0.76, yBot: 0.04, yBelt: 0.41, yDeck: 0.47, wBot: 0.93, wBelt: 1.00, wDeck: 0.80, crown: 0.03 },
          { zNorm: 0.91, yBot: 0.06, yBelt: 0.31, yDeck: 0.35, wBot: 0.88, wBelt: 0.93, wDeck: 0.74, crown: 0.03 },
          { zNorm: 1.00, yBot: 0.11, yBelt: 0.21, yDeck: 0.24, wBot: 0.70, wBelt: 0.75, wDeck: 0.62, crown: 0.02 }
        ],
        cabin: [
          { zNorm: 0.14, yBot: 0.48, yBelt: 0.66, yDeck: 0.70, wBot: 0.72, wBelt: 0.62, wDeck: 0.50, crown: 0.03 },
          { zNorm: 0.32, yBot: 0.48, yBelt: 0.85, yDeck: 0.97, wBot: 0.80, wBelt: 0.68, wDeck: 0.54, crown: 0.05 },
          { zNorm: 0.56, yBot: 0.46, yBelt: 0.84, yDeck: 0.96, wBot: 0.80, wBelt: 0.68, wDeck: 0.54, crown: 0.05 },
          { zNorm: 0.74, yBot: 0.42, yBelt: 0.50, yDeck: 0.52, wBot: 0.76, wBelt: 0.66, wDeck: 0.56, crown: 0.02 }
        ]
      };
    case 'muscle':
      return {
        body: [
          { zNorm: 0.00, yBot: 0.10, yBelt: 0.40, yDeck: 0.50, wBot: 0.84, wBelt: 0.94, wDeck: 0.82, crown: 0.02 },
          { zNorm: 0.12, yBot: 0.05, yBelt: 0.46, yDeck: 0.55, wBot: 0.95, wBelt: 1.03, wDeck: 0.88, crown: 0.02 },
          { zNorm: 0.36, yBot: 0.04, yBelt: 0.46, yDeck: 0.55, wBot: 0.94, wBelt: 1.00, wDeck: 0.86, crown: 0.02 },
          { zNorm: 0.62, yBot: 0.04, yBelt: 0.47, yDeck: 0.55, wBot: 0.94, wBelt: 1.01, wDeck: 0.86, crown: 0.03 },
          { zNorm: 0.82, yBot: 0.05, yBelt: 0.46, yDeck: 0.53, wBot: 0.94, wBelt: 1.00, wDeck: 0.84, crown: 0.04 },
          { zNorm: 0.96, yBot: 0.07, yBelt: 0.39, yDeck: 0.45, wBot: 0.89, wBelt: 0.94, wDeck: 0.80, crown: 0.02 },
          { zNorm: 1.00, yBot: 0.10, yBelt: 0.32, yDeck: 0.38, wBot: 0.80, wBelt: 0.86, wDeck: 0.74, crown: 0.01 }
        ],
        cabin: [
          { zNorm: 0.14, yBot: 0.50, yBelt: 0.66, yDeck: 0.70, wBot: 0.76, wBelt: 0.68, wDeck: 0.58, crown: 0.02 },
          { zNorm: 0.28, yBot: 0.50, yBelt: 0.84, yDeck: 0.97, wBot: 0.82, wBelt: 0.72, wDeck: 0.62, crown: 0.04 },
          { zNorm: 0.48, yBot: 0.50, yBelt: 0.84, yDeck: 0.97, wBot: 0.82, wBelt: 0.72, wDeck: 0.62, crown: 0.04 },
          { zNorm: 0.62, yBot: 0.48, yBelt: 0.55, yDeck: 0.57, wBot: 0.80, wBelt: 0.72, wDeck: 0.64, crown: 0.02 }
        ]
      };
    case 'hatch':
      return {
        body: [
          { zNorm: 0.00, yBot: 0.10, yBelt: 0.42, yDeck: 0.53, wBot: 0.82, wBelt: 0.93, wDeck: 0.80, crown: 0.02 },
          { zNorm: 0.12, yBot: 0.05, yBelt: 0.47, yDeck: 0.56, wBot: 0.94, wBelt: 1.02, wDeck: 0.86, crown: 0.03 },
          { zNorm: 0.42, yBot: 0.04, yBelt: 0.47, yDeck: 0.56, wBot: 0.94, wBelt: 1.01, wDeck: 0.86, crown: 0.03 },
          { zNorm: 0.70, yBot: 0.04, yBelt: 0.46, yDeck: 0.54, wBot: 0.93, wBelt: 1.01, wDeck: 0.84, crown: 0.03 },
          { zNorm: 0.89, yBot: 0.06, yBelt: 0.37, yDeck: 0.43, wBot: 0.88, wBelt: 0.94, wDeck: 0.78, crown: 0.03 },
          { zNorm: 1.00, yBot: 0.10, yBelt: 0.27, yDeck: 0.32, wBot: 0.74, wBelt: 0.80, wDeck: 0.68, crown: 0.02 }
        ],
        cabin: [
          { zNorm: 0.04, yBot: 0.52, yBelt: 0.76, yDeck: 0.92, wBot: 0.78, wBelt: 0.68, wDeck: 0.58, crown: 0.03 },
          { zNorm: 0.24, yBot: 0.52, yBelt: 0.84, yDeck: 0.98, wBot: 0.84, wBelt: 0.72, wDeck: 0.62, crown: 0.04 },
          { zNorm: 0.52, yBot: 0.50, yBelt: 0.83, yDeck: 0.97, wBot: 0.83, wBelt: 0.71, wDeck: 0.60, crown: 0.04 },
          { zNorm: 0.72, yBot: 0.48, yBelt: 0.54, yDeck: 0.56, wBot: 0.80, wBelt: 0.70, wDeck: 0.62, crown: 0.02 }
        ]
      };
    case 'rally_sedan':
      return {
        body: [
          { zNorm: 0.00, yBot: 0.10, yBelt: 0.38, yDeck: 0.50, wBot: 0.82, wBelt: 0.94, wDeck: 0.80, crown: 0.02 },
          { zNorm: 0.14, yBot: 0.04, yBelt: 0.45, yDeck: 0.55, wBot: 0.96, wBelt: 1.05, wDeck: 0.88, crown: 0.03 },
          { zNorm: 0.40, yBot: 0.04, yBelt: 0.45, yDeck: 0.54, wBot: 0.94, wBelt: 1.01, wDeck: 0.85, crown: 0.03 },
          { zNorm: 0.70, yBot: 0.04, yBelt: 0.45, yDeck: 0.52, wBot: 0.95, wBelt: 1.04, wDeck: 0.86, crown: 0.03 },
          { zNorm: 0.88, yBot: 0.06, yBelt: 0.37, yDeck: 0.43, wBot: 0.90, wBelt: 0.96, wDeck: 0.80, crown: 0.03 },
          { zNorm: 1.00, yBot: 0.10, yBelt: 0.28, yDeck: 0.33, wBot: 0.76, wBelt: 0.82, wDeck: 0.70, crown: 0.02 }
        ],
        cabin: [
          { zNorm: 0.14, yBot: 0.50, yBelt: 0.60, yDeck: 0.62, wBot: 0.74, wBelt: 0.66, wDeck: 0.56, crown: 0.02 },
          { zNorm: 0.28, yBot: 0.50, yBelt: 0.84, yDeck: 0.97, wBot: 0.82, wBelt: 0.70, wDeck: 0.60, crown: 0.04 },
          { zNorm: 0.52, yBot: 0.49, yBelt: 0.84, yDeck: 0.97, wBot: 0.82, wBelt: 0.70, wDeck: 0.60, crown: 0.04 },
          { zNorm: 0.70, yBot: 0.46, yBelt: 0.52, yDeck: 0.54, wBot: 0.79, wBelt: 0.68, wDeck: 0.60, crown: 0.02 }
        ]
      };
    case 'gt_coupe':
    case 'coupe_compact':
    default:
      return {
        body: [
          { zNorm: 0.00, yBot: 0.11, yBelt: 0.36, yDeck: 0.47, wBot: 0.78, wBelt: 0.92, wDeck: 0.76, crown: 0.02 },
          { zNorm: 0.12, yBot: 0.05, yBelt: 0.43, yDeck: 0.52, wBot: 0.94, wBelt: 1.03, wDeck: 0.84, crown: 0.03 },
          { zNorm: 0.36, yBot: 0.04, yBelt: 0.44, yDeck: 0.52, wBot: 0.93, wBelt: 1.00, wDeck: 0.82, crown: 0.03 },
          { zNorm: 0.64, yBot: 0.04, yBelt: 0.43, yDeck: 0.50, wBot: 0.92, wBelt: 1.01, wDeck: 0.82, crown: 0.03 },
          { zNorm: 0.86, yBot: 0.05, yBelt: 0.34, yDeck: 0.39, wBot: 0.88, wBelt: 0.94, wDeck: 0.76, crown: 0.03 },
          { zNorm: 1.00, yBot: 0.09, yBelt: 0.24, yDeck: 0.28, wBot: 0.74, wBelt: 0.79, wDeck: 0.66, crown: 0.02 }
        ],
        cabin: [
          { zNorm: 0.15, yBot: 0.47, yBelt: 0.64, yDeck: 0.68, wBot: 0.72, wBelt: 0.62, wDeck: 0.52, crown: 0.03 },
          { zNorm: 0.30, yBot: 0.47, yBelt: 0.84, yDeck: 0.97, wBot: 0.80, wBelt: 0.68, wDeck: 0.56, crown: 0.04 },
          { zNorm: 0.48, yBot: 0.46, yBelt: 0.83, yDeck: 0.96, wBot: 0.80, wBelt: 0.68, wDeck: 0.56, crown: 0.04 },
          { zNorm: 0.68, yBot: 0.44, yBelt: 0.50, yDeck: 0.52, wBot: 0.76, wBelt: 0.66, wDeck: 0.58, crown: 0.02 }
        ]
      };
  }
}

function buildRimGroup(rimDef, radius, width, metalMat, nutMat) {
  const g = new THREE.Group();
  const rimR = radius * 0.68;

  const barrel = new THREE.Mesh(new THREE.TorusGeometry(rimR, radius * 0.062, 8, 22), metalMat);
  barrel.rotation.y = Math.PI / 2;
  g.add(barrel);

  const innerBarrel = new THREE.Mesh(
    new THREE.CylinderGeometry(rimR * 0.94, rimR * 0.94, width * 0.74, 20, 1, true),
    metalMat
  );
  innerBarrel.rotation.z = Math.PI / 2;
  g.add(innerBarrel);

  const hub = new THREE.Mesh(new THREE.CylinderGeometry(radius * 0.16, radius * 0.19, width * 0.86, 12), metalMat);
  hub.rotation.z = Math.PI / 2;
  g.add(hub);

  if (rimDef.dish) {
    const disc = new THREE.Mesh(new THREE.CylinderGeometry(rimR * 0.92, rimR * 0.88, width * 0.12, 20), metalMat);
    disc.rotation.z = Math.PI / 2;
    disc.position.x = width * 0.30;
    g.add(disc);
  }

  const spokes = rimDef.spokes || 5;
  const spokeThick = rimDef.id === 'multi_spoke' ? 0.028 : (rimDef.id === 'aero_blade' ? 0.072 : 0.048);
  const spokeGeo = new THREE.BoxGeometry(width * 0.16, rimR * 1.82, radius * spokeThick);
  const count = (spokes % 2 === 0 && rimDef.id !== 'twin_y') ? spokes / 2 : spokes;
  for (let i = 0; i < count; i++) {
    const sp = new THREE.Mesh(spokeGeo, metalMat);
    sp.position.x = width * 0.32;
    sp.rotation.x = (i / spokes) * Math.PI * 2 + (rimDef.id === 'aero_blade' ? 0.25 : 0);
    g.add(sp);
  }

  const nut = new THREE.Mesh(new THREE.CylinderGeometry(radius * 0.09, radius * 0.09, width * 0.96, 6), nutMat);
  nut.rotation.z = Math.PI / 2;
  g.add(nut);

  return g;
}

function buildWheelAssembly(car, rimDef, isLeft, sharedMats) {
  const steerPivot = new THREE.Group();
  const spinGroup = new THREE.Group();
  steerPivot.add(spinGroup);

  const r = car.wheelRadius;
  const w = car.wheelWidth;

  const tire = new THREE.Mesh(new THREE.CylinderGeometry(r, r, w, 22, 1, false), sharedMats.tireMat);
  tire.rotation.z = Math.PI / 2;
  spinGroup.add(tire);

  const wallTorus = new THREE.Mesh(new THREE.TorusGeometry(r * 0.84, r * 0.155, 7, 22), sharedMats.tireSideMat);
  wallTorus.rotation.y = Math.PI / 2;
  wallTorus.scale.set(1, 1, 0.52);
  wallTorus.position.x = (isLeft ? -1 : 1) * (w * 0.35);
  spinGroup.add(wallTorus);

  const rim = buildRimGroup(rimDef, r, w, sharedMats.rimMat, sharedMats.nutMat);
  if (isLeft) rim.scale.x = -1;
  spinGroup.add(rim);

  const disc = new THREE.Mesh(new THREE.CylinderGeometry(r * 0.56, r * 0.56, w * 0.14, 18), sharedMats.rotorMat);
  disc.rotation.z = Math.PI / 2;
  spinGroup.add(disc);

  const caliper = new THREE.Mesh(new THREE.BoxGeometry(w * 0.32, r * 0.44, r * 0.32), sharedMats.caliperMat);
  caliper.position.set(0, 0, r * 0.34);
  steerPivot.add(caliper);

  return { steerPivot, spinGroup, rimRef: rim };
}

export function createVehicleMesh(car, paintDef, rimDef, opts = {}) {
  const quality = opts.quality || 'medium';
  const useClearcoat = quality === 'high' || !!opts.showcase;
  const root = new THREE.Group();
  const bodyGroup = new THREE.Group();
  root.add(bodyGroup);

  const paintColor = new THREE.Color(paintDef.hex || car.defaultColor);
  const paintMat = useClearcoat
    ? new THREE.MeshPhysicalMaterial({
        color: paintColor,
        metalness: paintDef.metalness ?? 0.84,
        roughness: paintDef.roughness ?? 0.16,
        clearcoat: 1.0,
        clearcoatRoughness: 0.055,
        envMapIntensity: 1.38
      })
    : new THREE.MeshStandardMaterial({
        color: paintColor,
        metalness: paintDef.metalness ?? 0.85,
        roughness: Math.min(0.22, (paintDef.roughness ?? 0.18) + 0.01),
        envMapIntensity: 1.32
      });

  const carbonMat = new THREE.MeshStandardMaterial({
    map: getCarbonTexture(),
    color: 0xffffff,
    metalness: 0.48,
    roughness: 0.30,
    envMapIntensity: 1.15
  });

  const glassMat = new THREE.MeshStandardMaterial({
    color: 0x071324,
    metalness: 0.92,
    roughness: 0.04,
    transparent: true,
    opacity: 0.84,
    envMapIntensity: 1.65
  });

  const darkTrimMat = new THREE.MeshStandardMaterial({
    color: 0x0b0f17,
    metalness: 0.28,
    roughness: 0.68
  });

  const pitchBlackMat = new THREE.MeshBasicMaterial({ color: 0x030406 });

  const chromeMat = new THREE.MeshStandardMaterial({
    color: 0xe8edf4,
    metalness: 0.98,
    roughness: 0.10,
    envMapIntensity: 1.5
  });

  const headlightMat = new THREE.MeshStandardMaterial({
    color: 0xffffff,
    emissive: 0xfff6dd,
    emissiveIntensity: 0.7,
    roughness: 0.06
  });

  const drlMat = new THREE.MeshBasicMaterial({
    color: car.silhouette === 'ev_hyper' ? 0x22d3ee : 0xf8fafc
  });

  const tailLightMat = new THREE.MeshStandardMaterial({
    color: 0x7f1d1d,
    emissive: 0xff1626,
    emissiveIntensity: 0.95,
    roughness: 0.12
  });

  const accentColor = car.silhouette === 'ev_hyper' ? 0x06b6d4 : (car.silhouette === 'hypercar' ? 0xf59e0b : 0xdc2626);
  const rotorMat = new THREE.MeshStandardMaterial({
    map: getRotorTexture(),
    metalness: 0.86,
    roughness: 0.26,
    emissive: new THREE.Color(0xff4500),
    emissiveIntensity: 0
  });

  const sharedWheelMats = {
    tireMat: new THREE.MeshStandardMaterial({ map: getTireTreadTexture(), color: 0x1b1d22, roughness: 0.88, metalness: 0.06 }),
    tireSideMat: new THREE.MeshStandardMaterial({ color: 0x121418, roughness: 0.82, metalness: 0.08 }),
    rimMat: new THREE.MeshStandardMaterial({
      color: new THREE.Color(rimDef.color || '#cbd5e1'),
      metalness: rimDef.id === 'rally_dish' ? 0.26 : 0.92,
      roughness: rimDef.id === 'rally_dish' ? 0.30 : 0.16,
      envMapIntensity: 1.4
    }),
    nutMat: new THREE.MeshStandardMaterial({ color: accentColor, metalness: 0.72, roughness: 0.28 }),
    rotorMat,
    caliperMat: new THREE.MeshStandardMaterial({ color: accentColor, metalness: 0.58, roughness: 0.30 })
  };

  // ---------------- 1. SCULPTED LOFTED BODY SHELL & GREENHOUSE ----------------
  const halfL = car.length * 0.5;
  const halfW = car.width * 0.5;
  const hSpan = car.height - car.groundClearance;
  const profiles = getCarLoftProfiles(car);

  const mainBody = new THREE.Mesh(buildLoftedShell(profiles.body, car.length, car.width, car.groundClearance, hSpan), paintMat);
  mainBody.name = 'mainBody';
  mainBody.castShadow = true;
  mainBody.receiveShadow = true;
  bodyGroup.add(mainBody);

  // Twin racing stripes along hood + roof accent
  const stripeMat = new THREE.MeshStandardMaterial({
    color: car.silhouette === 'ev_hyper' ? 0x22d3ee : (paintDef.id === 'obsidian' ? 0xf59e0b : 0x0f172a),
    metalness: 0.58,
    roughness: 0.22
  });
  [-0.085, 0.085].forEach((sOff) => {
    const hoodStripe = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.068, 0.024, car.length * 0.30), stripeMat);
    hoodStripe.position.set(sOff * car.width, car.groundClearance + hSpan * 0.435, -halfL * 0.54);
    hoodStripe.rotation.x = 0.125;
    bodyGroup.add(hoodStripe);
  });

  // Subtle metallic lower trim pinstripe on both flanks
  [-1, 1].forEach((side) => {
    const flankTrim = new THREE.Mesh(
      new THREE.BoxGeometry(0.025, 0.032, car.wheelbase * 0.78),
      new THREE.MeshBasicMaterial({ color: accentColor })
    );
    flankTrim.position.set(side * (halfW - 0.005), car.groundClearance + 0.095, 0);
    bodyGroup.add(flankTrim);
  });

  const cabin = new THREE.Mesh(buildLoftedShell(profiles.cabin, car.length, car.width, car.groundClearance, hSpan), glassMat);
  cabin.name = 'cabin';
  cabin.castShadow = true;
  bodyGroup.add(cabin);

  // Painted / carbon roof cap + subtle shark-fin roof antenna
  const roofLen = car.length * (car.silhouette === 'hatch' ? 0.36 : 0.24);
  const roofZ = car.silhouette === 'muscle' ? 0.26 : (car.silhouette === 'hatch' ? 0.30 : (car.silhouette === 'hypercar' ? -0.05 : 0.12));
  const roofCap = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.52, 0.042, roofLen),
    car.silhouette === 'hypercar' || car.silhouette === 'supercar' ? carbonMat : paintMat
  );
  roofCap.position.set(0, car.height - 0.015, roofZ);
  bodyGroup.add(roofCap);

  if (car.silhouette !== 'hypercar') {
    const antenna = new THREE.Mesh(new THREE.BoxGeometry(0.03, 0.09, 0.16), darkTrimMat);
    antenna.position.set(0, car.height + 0.03, roofZ + roofLen * 0.34);
    bodyGroup.add(antenna);
  }

  const underFloor = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.86, 0.06, car.length * 0.90), darkTrimMat);
  underFloor.position.set(0, car.groundClearance + 0.02, 0);
  bodyGroup.add(underFloor);

  // ---------------- 2. WHEEL ARCH FLARES & RECESSED WELLS ----------------
  const archZ = [-car.wheelbase * 0.5, car.wheelbase * 0.5];
  [-1, 1].forEach((side) => {
    archZ.forEach((az) => {
      const well = new THREE.Mesh(
        new THREE.CylinderGeometry(car.wheelRadius * 1.15, car.wheelRadius * 1.15, car.wheelWidth * 1.16, 14, 1, false, 0, Math.PI),
        darkTrimMat
      );
      well.rotation.z = Math.PI / 2;
      well.rotation.y = Math.PI;
      well.position.set(side * (halfW - car.wheelWidth * 0.62), car.wheelRadius * 0.98, az);
      bodyGroup.add(well);

      const flare = new THREE.Mesh(
        new THREE.TorusGeometry(car.wheelRadius * 1.14, 0.068, 6, 18, Math.PI),
        carbonMat
      );
      flare.rotation.y = Math.PI / 2;
      flare.position.set(side * (halfW - 0.02), car.wheelRadius * 1.00, az);
      bodyGroup.add(flare);
    });
  });

  // ---------------- 3. AERO KIT ----------------
  const splitter = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.99, 0.048, 0.44), carbonMat);
  splitter.position.set(0, car.groundClearance + 0.02, -halfL + 0.12);
  bodyGroup.add(splitter);

  if (car.silhouette === 'supercar' || car.silhouette === 'hypercar' || car.silhouette === 'gt_coupe' || car.silhouette === 'rally_sedan') {
    [-1, 1].forEach((side) => {
      const canard = new THREE.Mesh(new THREE.BoxGeometry(0.15, 0.09, 0.25), carbonMat);
      canard.position.set(side * (halfW * 0.96), car.groundClearance + 0.14, -halfL + 0.28);
      canard.rotation.x = 0.28;
      bodyGroup.add(canard);
    });
  }

  const frontGrille = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.58, hSpan * 0.17, 0.09), darkTrimMat);
  frontGrille.position.set(0, car.groundClearance + hSpan * 0.15, -halfL + 0.02);
  bodyGroup.add(frontGrille);

  const skirtGeo = new THREE.BoxGeometry(0.14, 0.082, car.wheelbase * 0.86);
  [-1, 1].forEach((side) => {
    const sk = new THREE.Mesh(skirtGeo, carbonMat);
    sk.position.set(side * (halfW - 0.02), car.groundClearance + 0.045, 0);
    bodyGroup.add(sk);
    const intake = new THREE.Mesh(new THREE.BoxGeometry(0.085, hSpan * 0.21, 0.44), darkTrimMat);
    intake.position.set(side * (halfW - 0.01), car.groundClearance + hSpan * 0.28, 0.36);
    bodyGroup.add(intake);
  });

  if (car.silhouette === 'muscle') {
    const scoop = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.34, 0.10, 0.88), carbonMat);
    scoop.position.set(0, car.groundClearance + hSpan * 0.54, -halfL * 0.48);
    bodyGroup.add(scoop);
  } else if (car.silhouette === 'rally_sedan') {
    const roofScoop = new THREE.Mesh(new THREE.BoxGeometry(0.28, 0.11, 0.42), carbonMat);
    roofScoop.position.set(0, car.height + 0.04, 0.04);
    bodyGroup.add(roofScoop);
    const fogGeo = new THREE.CylinderGeometry(0.075, 0.075, 0.07, 10);
    fogGeo.rotateX(Math.PI / 2);
    [-0.36, -0.12, 0.12, 0.36].forEach((fx) => {
      const pod = new THREE.Mesh(fogGeo, headlightMat);
      pod.position.set(fx, car.groundClearance + hSpan * 0.36, -halfL + 0.06);
      bodyGroup.add(pod);
    });
  } else if (car.silhouette === 'supercar' || car.silhouette === 'hypercar') {
    const engineDeck = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.44, 0.04, 0.92), darkTrimMat);
    engineDeck.position.set(0, car.groundClearance + hSpan * 0.52, halfL * 0.42);
    bodyGroup.add(engineDeck);
    if (car.silhouette === 'hypercar') {
      const fin = new THREE.Mesh(new THREE.BoxGeometry(0.036, 0.26, 0.88), carbonMat);
      fin.position.set(0, car.groundClearance + hSpan * 0.68, halfL * 0.46);
      bodyGroup.add(fin);
    }
  }

  // Rear diffuser + 5 aero strakes + F1 rain brake LED + PEYK license plate
  const diffuser = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.88, 0.17, 0.30), carbonMat);
  diffuser.position.set(0, car.groundClearance + 0.10, halfL - 0.09);
  bodyGroup.add(diffuser);
  const finGeo = new THREE.BoxGeometry(0.032, 0.16, 0.28);
  for (let i = -2; i <= 2; i++) {
    const fin = new THREE.Mesh(finGeo, carbonMat);
    fin.position.set(i * car.width * 0.145, car.groundClearance + 0.10, halfL - 0.02);
    bodyGroup.add(fin);
  }
  const f1Brake = new THREE.Mesh(new THREE.BoxGeometry(0.12, 0.055, 0.045), tailLightMat);
  f1Brake.position.set(0, car.groundClearance + 0.13, halfL + 0.055);
  bodyGroup.add(f1Brake);

  const tailY = car.groundClearance + hSpan * 0.37;
  const plateMesh = new THREE.Mesh(
    new THREE.PlaneGeometry(0.42, 0.125),
    new THREE.MeshBasicMaterial({ map: getLicensePlateTexture() })
  );
  plateMesh.position.set(0, tailY - 0.115, halfL + 0.035);
  bodyGroup.add(plateMesh);

  // ---------------- 4. INTERIOR (DASH, SEATS, HELMET, STEERING WHEEL) ----------------
  const cabinY = car.groundClearance + hSpan * 0.56;
  const dash = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.62, 0.18, 0.34), darkTrimMat);
  dash.position.set(0, cabinY, -0.32);
  bodyGroup.add(dash);
  const gaugeScreen = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.075, 0.03), new THREE.MeshBasicMaterial({ color: 0x38bdf8 }));
  gaugeScreen.position.set(-car.width * 0.16, cabinY + 0.07, -0.44);
  bodyGroup.add(gaugeScreen);

  const bolsterMat = new THREE.MeshStandardMaterial({ color: accentColor, roughness: 0.65 });
  [-1, 1].forEach((side) => {
    const seat = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.38, 0.14), darkTrimMat);
    seat.position.set(side * car.width * 0.18, cabinY + 0.06, 0.34);
    seat.rotation.x = -0.22;
    bodyGroup.add(seat);
    const bolster = new THREE.Mesh(new THREE.BoxGeometry(0.28, 0.06, 0.15), bolsterMat);
    bolster.position.set(side * car.width * 0.18, cabinY + 0.22, 0.30);
    bodyGroup.add(bolster);
  });
  // Stylized racing driver helmet in driver seat
  const helmet = new THREE.Mesh(
    new THREE.SphereGeometry(0.115, 10, 10),
    new THREE.MeshStandardMaterial({ color: 0xf1f5f9, roughness: 0.18, metalness: 0.45 })
  );
  helmet.position.set(-car.width * 0.18, cabinY + 0.23, 0.18);
  bodyGroup.add(helmet);

  const steeringWheelPivot = new THREE.Group();
  steeringWheelPivot.position.set(-car.width * 0.16, cabinY + 0.09, -0.22);
  steeringWheelPivot.rotation.x = 0.28;
  steeringWheelPivot.add(new THREE.Mesh(new THREE.TorusGeometry(0.135, 0.02, 7, 16), carbonMat));
  steeringWheelPivot.add(new THREE.Mesh(new THREE.BoxGeometry(0.25, 0.025, 0.02), chromeMat));
  const topMark = new THREE.Mesh(new THREE.BoxGeometry(0.03, 0.04, 0.03), new THREE.MeshBasicMaterial({ color: 0xef4444 }));
  topMark.position.set(0, 0.135, 0);
  steeringWheelPivot.add(topMark);
  bodyGroup.add(steeringWheelPivot);

  // Teardrop wing mirrors on stalks
  [-1, 1].forEach((side) => {
    const stalk = new THREE.Mesh(new THREE.BoxGeometry(0.14, 0.03, 0.04), carbonMat);
    stalk.position.set(side * (halfW - 0.12), cabinY + 0.02, -0.46);
    bodyGroup.add(stalk);
    const cap = new THREE.Mesh(new THREE.BoxGeometry(0.18, 0.085, 0.16), paintMat);
    cap.position.set(side * (halfW - 0.015), cabinY + 0.05, -0.48);
    bodyGroup.add(cap);
  });

  // ---------------- 5. 3D LED HEADLIGHTS, TAILLIGHTS & ADDITIVE GLOW BLOOMS ----------------
  const headY = car.groundClearance + hSpan * 0.29;
  const glowTex = getGlowSpriteTexture();
  const headlightFlares = [];
  const taillightFlares = [];

  [-1, 1].forEach((side) => {
    const housing = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.10, 0.12), darkTrimMat);
    housing.position.set(side * (halfW * 0.62), headY, -halfL + 0.12);
    housing.rotation.y = side * -0.22;
    bodyGroup.add(housing);
    const lens = new THREE.Mesh(new THREE.BoxGeometry(0.30, 0.055, 0.06), headlightMat);
    lens.position.set(side * (halfW * 0.62), headY, -halfL + 0.06);
    lens.rotation.y = side * -0.22;
    bodyGroup.add(lens);
    const drl = new THREE.Mesh(new THREE.BoxGeometry(0.35, 0.024, 0.062), drlMat);
    drl.position.set(side * (halfW * 0.62), headY + 0.04, -halfL + 0.05);
    drl.rotation.y = side * -0.22;
    bodyGroup.add(drl);

    const hFlare = new THREE.Sprite(
      new THREE.SpriteMaterial({
        map: glowTex,
        color: 0xfff5d6,
        transparent: true,
        opacity: 0,
        blending: THREE.AdditiveBlending,
        depthWrite: false
      })
    );
    hFlare.position.set(side * (halfW * 0.62), headY, -halfL - 0.06);
    hFlare.scale.set(0.95, 0.95, 1);
    bodyGroup.add(hFlare);
    headlightFlares.push(hFlare);
  });

  const tailHousing = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.88, 0.115, 0.08), darkTrimMat);
  tailHousing.position.set(0, tailY, halfL - 0.03);
  bodyGroup.add(tailHousing);
  const tailBar = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.82, 0.05, 0.062), tailLightMat);
  tailBar.position.set(0, tailY, halfL + 0.012);
  bodyGroup.add(tailBar);

  [-1, 1].forEach((side) => {
    const tailBlade = new THREE.Mesh(new THREE.BoxGeometry(0.25, 0.095, 0.072), tailLightMat);
    tailBlade.position.set(side * (halfW * 0.68), tailY, halfL + 0.008);
    bodyGroup.add(tailBlade);

    const tFlare = new THREE.Sprite(
      new THREE.SpriteMaterial({
        map: glowTex,
        color: 0xff1e2d,
        transparent: true,
        opacity: 0.25,
        blending: THREE.AdditiveBlending,
        depthWrite: false
      })
    );
    tFlare.position.set(side * (halfW * 0.66), tailY, halfL + 0.10);
    tFlare.scale.set(0.95, 0.72, 1);
    bodyGroup.add(tFlare);
    taillightFlares.push(tFlare);
  });

  // Ground-projected additive headlight beam cone (fast & cinematic at night/sunset/rain!)
  let beamConeMesh = null;
  if (opts.withHeadlightBeams) {
    beamConeMesh = new THREE.Mesh(
      new THREE.PlaneGeometry(car.width * 3.8, 22),
      new THREE.MeshBasicMaterial({
        map: getBeamConeTexture(),
        color: 0xfff3c4,
        transparent: true,
        opacity: 0,
        blending: THREE.AdditiveBlending,
        depthWrite: false,
        side: THREE.DoubleSide
      })
    );
    beamConeMesh.rotation.x = -Math.PI / 2;
    beamConeMesh.position.set(0, 0.08, -halfL - 10.6);
    root.add(beamConeMesh);
  }

  // ---------------- 6. REAR WING / SPOILER ----------------
  let activeWingPivot = null;
  const wingZ = halfL - 0.24;
  const trunkY = car.groundClearance + hSpan * 0.48;
  if (car.wingStyle === 'lip') {
    const lip = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.80, 0.068, 0.19), carbonMat);
    lip.position.set(0, trunkY + 0.03, halfL - 0.12);
    lip.rotation.x = 0.25;
    bodyGroup.add(lip);
  } else if (car.wingStyle === 'hatch_wing') {
    const wing = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.82, 0.06, 0.30), carbonMat);
    wing.position.set(0, car.height + 0.04, halfL - 0.28);
    bodyGroup.add(wing);
  } else {
    const h = car.spoilerHeight || 0.24;
    [-1, 1].forEach((side) => {
      const pylon = new THREE.Mesh(new THREE.BoxGeometry(0.042, h, 0.18), carbonMat);
      pylon.position.set(side * car.width * 0.26, trunkY + h * 0.48, wingZ);
      pylon.rotation.x = -0.18;
      bodyGroup.add(pylon);
    });
    activeWingPivot = new THREE.Group();
    activeWingPivot.position.set(0, trunkY + h, wingZ);
    activeWingPivot.add(new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.96, 0.044, 0.33), carbonMat));
    [-1, 1].forEach((side) => {
      const endplate = new THREE.Mesh(new THREE.BoxGeometry(0.034, 0.19, 0.39), paintMat);
      endplate.position.set(side * car.width * 0.48, 0.01, 0);
      activeWingPivot.add(endplate);
    });
    bodyGroup.add(activeWingPivot);
  }

  // ---------------- 7. HOLLOW EXHAUST TIPS, PLASMA NITRO FLAMES & BACKFIRE ----------------
  const flames = [];
  const exhaustLocalOffsets = [];
  if (car.silhouette !== 'ev_hyper') {
    const pipeGeo = new THREE.CylinderGeometry(0.066, 0.072, 0.22, 14, 1, true);
    const boreGeo = new THREE.CircleGeometry(0.056, 12);
    const outerFlameGeo = new THREE.ConeGeometry(0.088, 1.05, 10);
    outerFlameGeo.rotateX(Math.PI / 2);
    const innerFlameGeo = new THREE.ConeGeometry(0.046, 0.72, 8);
    innerFlameGeo.rotateX(Math.PI / 2);

    const offsets = (car.silhouette === 'supercar' || car.silhouette === 'hypercar')
      ? [-0.30, -0.13, 0.13, 0.30]
      : [-0.26, 0.26];
    const exY = car.groundClearance + 0.125;

    offsets.forEach((offX) => {
      const pipe = new THREE.Mesh(pipeGeo, chromeMat);
      pipe.rotation.x = Math.PI / 2;
      pipe.position.set(offX, exY, halfL + 0.04);
      bodyGroup.add(pipe);

      // Dark hollow interior bore disc
      const bore = new THREE.Mesh(boreGeo, pitchBlackMat);
      bore.position.set(offX, exY, halfL + 0.145);
      bodyGroup.add(bore);

      // Layered plasma flame group (outer cyan/orange + inner white-hot core + glow sprite)
      const fGroup = new THREE.Group();
      fGroup.position.set(offX, exY, halfL + 0.16);
      const outerMat = new THREE.MeshBasicMaterial({
        color: 0x38bdf8, transparent: true, opacity: 0.88, blending: THREE.AdditiveBlending, depthWrite: false
      });
      const outerMesh = new THREE.Mesh(outerFlameGeo, outerMat);
      outerMesh.position.z = 0.44;
      fGroup.add(outerMesh);

      const innerMat = new THREE.MeshBasicMaterial({
        color: 0xffffff, transparent: true, opacity: 0.96, blending: THREE.AdditiveBlending, depthWrite: false
      });
      const innerMesh = new THREE.Mesh(innerFlameGeo, innerMat);
      innerMesh.position.z = 0.28;
      fGroup.add(innerMesh);

      const fGlow = new THREE.Sprite(
        new THREE.SpriteMaterial({
          map: glowTex, color: 0x38bdf8, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false
        })
      );
      fGlow.position.z = 0.08;
      fGlow.scale.set(0.55, 0.55, 1);
      fGroup.add(fGlow);

      fGroup.visible = false;
      bodyGroup.add(fGroup);
      flames.push({ group: fGroup, outerMat, glowMat: fGlow.material });

      exhaustLocalOffsets.push(new THREE.Vector3(offX, exY, halfL + 0.16));
    });
  } else {
    const evBlade = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.78, 0.036, 0.05), drlMat);
    evBlade.position.set(0, headY - 0.03, -halfL + 0.02);
    bodyGroup.add(evBlade);
  }

  // Dynamic headlight SpotLight (only on player car to save GPU!)
  let spotLights = null;
  if (opts.withHeadlightBeams) {
    spotLights = [];
    const targetObj = new THREE.Object3D();
    targetObj.position.set(0, 0.1, -34);
    root.add(targetObj);
    const beam = new THREE.SpotLight(0xfff4d6, 0, 62, Math.PI * 0.25, 0.52, 1.30);
    beam.position.set(0, headY + 0.16, -halfL - 0.12);
    beam.target = targetObj;
    root.add(beam);
    spotLights.push(beam);
  }

  // ---------------- 8. FOUR WHEEL ASSEMBLIES ----------------
  const trackHalfW = halfW - car.wheelWidth * 0.44;
  const frontZ = -car.wheelbase * 0.5;
  const rearZ = car.wheelbase * 0.5;
  const wheelCoords = [
    { x: -trackHalfW, z: frontZ, left: true },
    { x: trackHalfW, z: frontZ, left: false },
    { x: -trackHalfW, z: rearZ, left: true },
    { x: trackHalfW, z: rearZ, left: false }
  ];
  const wheels = wheelCoords.map((wc) => {
    const asm = buildWheelAssembly(car, rimDef, wc.left, sharedWheelMats);
    asm.steerPivot.position.set(wc.x, car.wheelRadius, wc.z);
    root.add(asm.steerPivot);
    return { ...asm, baseX: wc.x, baseZ: wc.z, isLeft: wc.left };
  });

  const rearWheelLocalOffsets = [
    new THREE.Vector3(-trackHalfW, 0.08, rearZ + car.wheelRadius * 0.55),
    new THREE.Vector3(trackHalfW, 0.08, rearZ + car.wheelRadius * 0.55)
  ];

  // Soft radial automotive contact shadow under car (replaces flat black box!)
  const blobShadow = new THREE.Mesh(
    new THREE.PlaneGeometry(car.width * 1.48, car.length * 1.32),
    new THREE.MeshBasicMaterial({
      map: getBlobShadowTexture(),
      transparent: true,
      opacity: 0.72,
      depthWrite: false
    })
  );
  blobShadow.rotation.x = -Math.PI / 2;
  blobShadow.position.y = 0.032;
  root.add(blobShadow);

  const meshApi = {
    root,
    bodyGroup,
    paintMat,
    headlightMat,
    tailLightMat,
    rotorMat,
    steeringWheelPivot,
    activeWingPivot,
    flames,
    headlightFlares,
    taillightFlares,
    beamConeMesh,
    spotLights,
    wheels,
    car,
    exhaustLocalOffsets,
    rearWheelLocalOffsets,
    _backfireTimer: 0,
    _brakeHeat: 0,
    triggerBackfire(duration = 0.14) {
      this._backfireTimer = Math.max(this._backfireTimer, duration);
    },
    _exhaustWorldScratch: exhaustLocalOffsets.map(() => new THREE.Vector3()),
    _rearWheelWorldScratch: rearWheelLocalOffsets.map(() => new THREE.Vector3()),
    getExhaustWorldPositions(outArr) {
      outArr.length = 0;
      if (exhaustLocalOffsets.length === 0) return outArr;
      root.updateMatrixWorld(false);
      for (let i = 0; i < exhaustLocalOffsets.length; i++) {
        const v = this._exhaustWorldScratch[i];
        v.copy(exhaustLocalOffsets[i]).applyMatrix4(bodyGroup.matrixWorld);
        outArr.push(v);
      }
      return outArr;
    },
    getRearWheelWorldPositions(outArr) {
      outArr.length = 0;
      root.updateMatrixWorld(false);
      for (let i = 0; i < rearWheelLocalOffsets.length; i++) {
        const v = this._rearWheelWorldScratch[i];
        v.copy(rearWheelLocalOffsets[i]).applyMatrix4(root.matrixWorld);
        outArr.push(v);
      }
      return outArr;
    },
    setPaint(newPaint) {
      paintMat.color.set(newPaint.hex);
      paintMat.metalness = newPaint.metalness ?? 0.84;
      paintMat.roughness = newPaint.roughness ?? 0.16;
      paintMat.needsUpdate = true;
    },
    setRim(newRim) {
      sharedWheelMats.rimMat.color.set(newRim.color || '#cbd5e1');
      sharedWheelMats.rimMat.metalness = newRim.id === 'rally_dish' ? 0.26 : 0.92;
      sharedWheelMats.rimMat.roughness = newRim.id === 'rally_dish' ? 0.30 : 0.16;
      wheels.forEach((w) => {
        if (w.rimRef) w.spinGroup.remove(w.rimRef);
        const nr = buildRimGroup(newRim, car.wheelRadius, car.wheelWidth, sharedWheelMats.rimMat, sharedWheelMats.nutMat);
        if (w.isLeft) nr.scale.x = -1;
        w.spinGroup.add(nr);
        w.rimRef = nr;
      });
    }
  };
  return meshApi;
}

export function updateVehicleVisual(meshObj, state, timeSec = 0, dtSec = 0.016) {
  const {
    root, bodyGroup, headlightMat, tailLightMat, rotorMat,
    steeringWheelPivot, activeWingPivot, flames,
    headlightFlares, taillightFlares, beamConeMesh, spotLights, wheels, car
  } = meshObj;

  root.position.set(state.x, state.y, state.z);
  root.rotation.order = 'YXZ';
  root.rotation.y = state.yaw;

  const avgComp = (state.wheels[0].suspComp + state.wheels[1].suspComp + state.wheels[2].suspComp + state.wheels[3].suspComp) * 0.25;
  bodyGroup.position.y = Math.max(-0.08, Math.min(0.06, 0.07 - avgComp));
  bodyGroup.rotation.order = 'YXZ';
  bodyGroup.rotation.x = state.pitch;
  bodyGroup.rotation.z = -state.roll;

  for (let i = 0; i < 4; i++) {
    const ws = state.wheels[i];
    const wm = wheels[i];
    if (i < 2) wm.steerPivot.rotation.y = -state.steerAngle;
    wm.steerPivot.position.y = car.wheelRadius + Math.max(-0.04, Math.min(0.07, ws.suspComp - 0.06));
    wm.spinGroup.rotation.x = -ws.spinRad;
  }

  if (steeringWheelPivot) steeringWheelPivot.rotation.z = state.steerAngle * 3.8;
  if (activeWingPivot) activeWingPivot.rotation.x = state.isBraking ? 0.36 : (state.speedMs > 45 ? 0.10 : 0.02);

  // Headlight intensity, flare bloom & projected beam cone
  const lightsOn = !!state.lightsOn;
  headlightMat.emissiveIntensity = lightsOn ? 3.4 : 0.45;
  if (headlightFlares) {
    for (let i = 0; i < headlightFlares.length; i++) {
      headlightFlares[i].material.opacity = lightsOn ? 0.72 : 0.0;
    }
  }
  if (beamConeMesh) {
    beamConeMesh.visible = lightsOn;
    beamConeMesh.material.opacity = lightsOn ? 0.46 : 0.0;
  }
  if (spotLights) {
    for (let i = 0; i < spotLights.length; i++) {
      spotLights[i].visible = lightsOn;
      spotLights[i].intensity = lightsOn ? 95 : 0;
    }
  }

  // Taillight & brake light intensity + red additive glow flare
  const braking = !!state.isBraking;
  tailLightMat.emissiveIntensity = braking ? 5.6 : (lightsOn ? 2.1 : 0.65);
  if (taillightFlares) {
    const tOp = braking ? 0.86 : (lightsOn ? 0.42 : 0.08);
    const tSc = braking ? 1.25 : 0.88;
    for (let i = 0; i < taillightFlares.length; i++) {
      taillightFlares[i].material.opacity = tOp;
      taillightFlares[i].scale.set(tSc, tSc * 0.72, 1);
    }
  }

  // Glowing hot brake rotors under heavy high-speed braking
  if (rotorMat) {
    const heating = (braking && state.speedMs > 12) ? 1.55 : -0.42;
    meshObj._brakeHeat = Math.max(0, Math.min(1, meshObj._brakeHeat + heating * dtSec));
    rotorMat.emissiveIntensity = meshObj._brakeHeat * 1.45;
  }

  // Multi-layer Nitro plasma flames & gear-shift exhaust backfire pops
  if (meshObj._backfireTimer > 0) {
    meshObj._backfireTimer = Math.max(0, meshObj._backfireTimer - dtSec);
  }
  const nitroOn = !!state.nitroActive;
  const backfireOn = meshObj._backfireTimer > 0;
  if (flames && flames.length > 0) {
    const show = nitroOn || backfireOn;
    for (let i = 0; i < flames.length; i++) {
      const fl = flames[i];
      fl.group.visible = show;
      if (show) {
        const flicker = 0.82 + Math.sin(timeSec * 56 + i * 2.1) * 0.34;
        if (nitroOn) {
          fl.outerMat.color.setHex(0x38bdf8);
          fl.glowMat.color.setHex(0x38bdf8);
          fl.group.scale.set(0.95 + flicker * 0.16, 0.95 + flicker * 0.16, flicker * 1.48);
        } else {
          // Warm orange-amber backfire pop on gear shift / redline!
          fl.outerMat.color.setHex(0xff7b1a);
          fl.glowMat.color.setHex(0xff5500);
          const popScale = 0.65 + (meshObj._backfireTimer / 0.14) * 0.65;
          fl.group.scale.set(popScale, popScale, popScale * 0.95 * flicker);
        }
      }
    }
  }
}

export function disposeObject3D(obj) {
  if (!obj) return;
  const cachedTexSet = new Set(Object.values(TEX_CACHE).filter(Boolean));
  const disposedMats = new Set();
  const disposedGeos = new Set();
  const canDisposeTex = (t) => t && !cachedTexSet.has(t) && !(t.userData && t.userData.cached);
  const disposeMat = (m) => {
    if (!m || disposedMats.has(m)) return;
    disposedMats.add(m);
    if (canDisposeTex(m.map)) m.map.dispose();
    if (canDisposeTex(m.roughnessMap)) m.roughnessMap.dispose();
    if (canDisposeTex(m.emissiveMap)) m.emissiveMap.dispose();
    if (canDisposeTex(m.normalMap)) m.normalMap.dispose();
    if (canDisposeTex(m.bumpMap)) m.bumpMap.dispose();
    m.dispose();
  };
  obj.traverse((child) => {
    if (child.geometry && !disposedGeos.has(child.geometry)) {
      disposedGeos.add(child.geometry);
      child.geometry.dispose();
    }
    if (child.material) {
      if (Array.isArray(child.material)) child.material.forEach(disposeMat);
      else disposeMat(child.material);
    }
  });
}
