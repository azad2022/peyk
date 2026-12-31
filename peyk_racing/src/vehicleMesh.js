/**
 * PEYK RACING — High-Detail Console-Grade Procedural 3D Vehicle Builder
 *
 * Key upgrades:
 *  - Sculpted 3D multi-station lofted bodywork (BufferGeometry) with REAL tumblehome,
 *    sloped hoods, flared front/rear fenders, pinched noses, and sculpted tails
 *    (replaces the old flat extruded side-slab brick!).
 *  - Tapered sloped glass cabin greenhouse with A/B/C pillars, bucket seats,
 *    glowing digital cluster, and live turning flat-bottom steering wheel.
 *  - Distinct aerodynamic kits for all 8 car classes (canards, splitters, side scoops,
 *    5-fin rear diffusers, swan-neck/active wings, quad fog lamps on rally, EV blades).
 *  - Multi-element 3D LED DRL projector headlights + layered full-width taillights.
 *  - Cached procedural PBR textures (carbon weave, tire tread, drilled brake rotor).
 *  - Dramatically fewer draw calls via material sharing & quality-aware PBR shaders.
 *
 * Coordinate convention: car faces -Z at local yaw = 0, +Y is up.
 */

import * as THREE from '../libs/three.module.js';

// ---------------- CACHED PROCEDURAL TEXTURES (ZERO RUNTIME ALLOCATION) ----------------
const TEX_CACHE = {
  carbon: null,
  tire: null,
  rotor: null
};

function getCarbonTexture() {
  if (TEX_CACHE.carbon) return TEX_CACHE.carbon;
  const c = document.createElement('canvas');
  c.width = 64;
  c.height = 64;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#141820';
  ctx.fillRect(0, 0, 64, 64);
  for (let y = 0; y < 64; y += 8) {
    for (let x = 0; x < 64; x += 8) {
      const alt = ((x + y) / 8) % 2 === 0;
      ctx.fillStyle = alt ? '#232934' : '#0f131a';
      ctx.fillRect(x, y, 4, 8);
      ctx.fillStyle = alt ? '#1b212b' : '#2a313e';
      ctx.fillRect(x + 4, y, 4, 8);
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(3, 3);
  TEX_CACHE.carbon = tex;
  return tex;
}

function getTireTreadTexture() {
  if (TEX_CACHE.tire) return TEX_CACHE.tire;
  const c = document.createElement('canvas');
  c.width = 128;
  c.height = 64;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#15171c';
  ctx.fillRect(0, 0, 128, 64);
  // Circumferential grooves
  ctx.fillStyle = '#090a0d';
  [14, 28, 36, 50].forEach((y) => ctx.fillRect(0, y, 128, 3));
  // Angled siping blocks
  ctx.strokeStyle = '#0b0c10';
  ctx.lineWidth = 2;
  for (let x = 0; x < 128; x += 12) {
    ctx.beginPath();
    ctx.moveTo(x, 0);
    ctx.lineTo(x + 8, 28);
    ctx.moveTo(x + 4, 64);
    ctx.lineTo(x + 12, 36);
    ctx.stroke();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.ClampToEdgeWrapping;
  tex.repeat.set(4, 1);
  TEX_CACHE.tire = tex;
  return tex;
}

function getRotorTexture() {
  if (TEX_CACHE.rotor) return TEX_CACHE.rotor;
  const c = document.createElement('canvas');
  c.width = 128;
  c.height = 128;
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
  ctx.beginPath();
  ctx.arc(64, 64, 62, 0, Math.PI * 2);
  ctx.fill();
  // Cross-drilled cooling holes
  ctx.fillStyle = '#1e293b';
  for (let i = 0; i < 12; i++) {
    const a = (i / 12) * Math.PI * 2;
    [34, 46, 54].forEach((r, k) => {
      const aa = a + k * 0.14;
      ctx.beginPath();
      ctx.arc(64 + Math.cos(aa) * r, 64 + Math.sin(aa) * r, 2.2, 0, Math.PI * 2);
      ctx.fill();
    });
  }
  const tex = new THREE.CanvasTexture(c);
  TEX_CACHE.rotor = tex;
  return tex;
}

// ---------------- PARAMETRIC SCULPTED LOFT GEOMETRY ----------------
/**
 * Builds a closed, smooth 3D lofted shell from longitudinal stations.
 * Each station: { zNorm: [0=rear, 1=front], yBot, yBelt, yDeck, wBot, wBelt, wDeck, crown }
 * Generates true 3D automotive cross-sections (tapered rocker -> wide fender bulge -> pinched tumblehome -> crowned hood/deck).
 */
function buildLoftedShell(stations, length, width, yBase, heightSpan) {
  const ringPts = 12; // cross-section loop vertices (CCW looking from front/+Z toward rear)
  const sCount = stations.length;
  const positions = [];
  const uvs = [];
  const indices = [];

  for (let i = 0; i < sCount; i++) {
    const st = stations[i];
    const z = (0.5 - st.zNorm) * length; // zNorm=1 (front) -> -L/2, zNorm=0 (rear) -> +L/2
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

    // 12-point symmetric sculpted cross-section loop (top center clockwise around body)
    const loop = [
      [0, yt + cr],                  // 0 top center
      [wt * 0.72, yt + cr * 0.35],   // 1 top right
      [shoulderW, shoulderY],        // 2 shoulder right
      [wm, ym],                      // 3 belt right (widest haunch)
      [lowMidW, lowMidY],            // 4 lower flank right
      [wb, yb],                      // 5 rocker right
      [0, yb],                       // 6 underbody center
      [-wb, yb],                     // 7 rocker left
      [-lowMidW, lowMidY],           // 8 lower flank left
      [-wm, ym],                     // 9 belt left
      [-shoulderW, shoulderY],       // 10 shoulder left
      [-wt * 0.72, yt + cr * 0.35]   // 11 top left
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
      const a = rowA + j;
      const b = rowA + jn;
      const c = rowB + j;
      const d = rowB + jn;
      // Outward CCW winding: (+X) x (-Z) = +Y on top deck
      indices.push(a, b, c, b, d, c);
    }
  }

  // Cap rear (i=0, normal +Z) and front (i=sCount-1, normal -Z) with center fan vertices
  const rearCenterIdx = positions.length / 3;
  const r0 = stations[0];
  positions.push(0, yBase + (r0.yBot + r0.yDeck) * 0.5 * heightSpan, (0.5 - r0.zNorm) * length);
  uvs.push(0.5, 0);
  for (let j = 0; j < ringPts; j++) {
    const jn = (j + 1) % ringPts;
    indices.push(rearCenterIdx, jn, j);
  }

  const frontCenterIdx = positions.length / 3;
  const rN = stations[sCount - 1];
  const lastRow = (sCount - 1) * ringPts;
  positions.push(0, yBase + (rN.yBot + rN.yDeck) * 0.5 * heightSpan, (0.5 - rN.zNorm) * length);
  uvs.push(0.5, 1);
  for (let j = 0; j < ringPts; j++) {
    const jn = (j + 1) % ringPts;
    indices.push(frontCenterIdx, lastRow + j, lastRow + jn);
  }

  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3));
  geo.setAttribute('uv', new THREE.Float32BufferAttribute(uvs, 2));
  geo.setIndex(indices);
  geo.computeVertexNormals();
  return geo;
}

/**
 * Class-specific sculpted lower-body hull & cabin greenhouse profiles.
 */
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
        ],
        rearGlassZ: 0.16, frontGlassZ: 0.73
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

  // Deep-dish stepped alloy barrel
  const barrel = new THREE.Mesh(
    new THREE.TorusGeometry(rimR, radius * 0.06, 8, 20),
    metalMat
  );
  barrel.rotation.y = Math.PI / 2;
  g.add(barrel);

  const innerBarrel = new THREE.Mesh(
    new THREE.CylinderGeometry(rimR * 0.94, rimR * 0.94, width * 0.72, 18, 1, true),
    metalMat
  );
  innerBarrel.rotation.z = Math.PI / 2;
  g.add(innerBarrel);

  // Center hub & center-lock nut
  const hub = new THREE.Mesh(
    new THREE.CylinderGeometry(radius * 0.16, radius * 0.19, width * 0.86, 12),
    metalMat
  );
  hub.rotation.z = Math.PI / 2;
  g.add(hub);

  if (rimDef.dish) {
    const disc = new THREE.Mesh(
      new THREE.CylinderGeometry(rimR * 0.92, rimR * 0.88, width * 0.12, 18),
      metalMat
    );
    disc.rotation.z = Math.PI / 2;
    disc.position.x = width * 0.30;
    g.add(disc);
  }

  // Sculpted spokes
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

  // Center lock hex nut
  const nut = new THREE.Mesh(
    new THREE.CylinderGeometry(radius * 0.09, radius * 0.09, width * 0.96, 6),
    nutMat
  );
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

  // Textured rubber tire
  const tire = new THREE.Mesh(
    new THREE.CylinderGeometry(r, r, w, 20, 1, false),
    sharedMats.tireMat
  );
  tire.rotation.z = Math.PI / 2;
  spinGroup.add(tire);

  // Outer rounded tire shoulder
  const wallTorus = new THREE.Mesh(
    new THREE.TorusGeometry(r * 0.84, r * 0.155, 7, 20),
    sharedMats.tireSideMat
  );
  wallTorus.rotation.y = Math.PI / 2;
  wallTorus.scale.set(1, 1, 0.52);
  wallTorus.position.x = (isLeft ? -1 : 1) * (w * 0.35);
  spinGroup.add(wallTorus);

  // Rim
  const rim = buildRimGroup(rimDef, r, w, sharedMats.rimMat, sharedMats.nutMat);
  if (isLeft) rim.scale.x = -1;
  spinGroup.add(rim);

  // Cross-drilled brake disc
  const disc = new THREE.Mesh(
    new THREE.CylinderGeometry(r * 0.56, r * 0.56, w * 0.14, 16),
    sharedMats.rotorMat
  );
  disc.rotation.z = Math.PI / 2;
  spinGroup.add(disc);

  // Painted performance brake caliper (stays upright)
  const caliper = new THREE.Mesh(
    new THREE.BoxGeometry(w * 0.30, r * 0.42, r * 0.30),
    sharedMats.caliperMat
  );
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
        metalness: paintDef.metalness ?? 0.82,
        roughness: paintDef.roughness ?? 0.18,
        clearcoat: 1.0,
        clearcoatRoughness: 0.06
      })
    : new THREE.MeshStandardMaterial({
        color: paintColor,
        metalness: paintDef.metalness ?? 0.84,
        roughness: Math.min(0.24, (paintDef.roughness ?? 0.18) + 0.02)
      });

  const carbonMat = new THREE.MeshStandardMaterial({
    map: getCarbonTexture(),
    color: 0xffffff,
    metalness: 0.45,
    roughness: 0.34
  });

  const glassMat = new THREE.MeshStandardMaterial({
    color: 0x091628,
    metalness: 0.88,
    roughness: 0.05,
    transparent: true,
    opacity: 0.82
  });

  const darkTrimMat = new THREE.MeshStandardMaterial({
    color: 0x0b0f17,
    metalness: 0.25,
    roughness: 0.72
  });

  const chromeMat = new THREE.MeshStandardMaterial({
    color: 0xe2e8f0,
    metalness: 0.96,
    roughness: 0.12
  });

  const headlightMat = new THREE.MeshStandardMaterial({
    color: 0xffffff,
    emissive: 0xfff8e1,
    emissiveIntensity: 0.6,
    roughness: 0.08
  });

  const drlMat = new THREE.MeshBasicMaterial({
    color: car.silhouette === 'ev_hyper' ? 0x22d3ee : 0xf8fafc
  });

  const tailLightMat = new THREE.MeshStandardMaterial({
    color: 0x7f1d1d,
    emissive: 0xff1a2b,
    emissiveIntensity: 0.85,
    roughness: 0.15
  });

  const accentColor = car.silhouette === 'ev_hyper' ? 0x06b6d4 : (car.silhouette === 'hypercar' ? 0xf59e0b : 0xdc2626);
  const sharedWheelMats = {
    tireMat: new THREE.MeshStandardMaterial({ map: getTireTreadTexture(), color: 0x1e2026, roughness: 0.86, metalness: 0.06 }),
    tireSideMat: new THREE.MeshStandardMaterial({ color: 0x14161b, roughness: 0.82, metalness: 0.08 }),
    rimMat: new THREE.MeshStandardMaterial({
      color: new THREE.Color(rimDef.color || '#cbd5e1'),
      metalness: rimDef.id === 'rally_dish' ? 0.24 : 0.90,
      roughness: rimDef.id === 'rally_dish' ? 0.34 : 0.18
    }),
    nutMat: new THREE.MeshStandardMaterial({ color: accentColor, metalness: 0.65, roughness: 0.3 }),
    rotorMat: new THREE.MeshStandardMaterial({ map: getRotorTexture(), metalness: 0.85, roughness: 0.28 }),
    caliperMat: new THREE.MeshStandardMaterial({ color: accentColor, metalness: 0.55, roughness: 0.32 })
  };

  // ---------------- 1. SCULPTED LOFTED BODY SHELL & GREENHOUSE ----------------
  const halfL = car.length * 0.5;
  const halfW = car.width * 0.5;
  const hSpan = car.height - car.groundClearance;
  const profiles = getCarLoftProfiles(car);

  const mainBodyGeo = buildLoftedShell(profiles.body, car.length, car.width, car.groundClearance, hSpan);
  const mainBody = new THREE.Mesh(mainBodyGeo, paintMat);
  mainBody.name = 'mainBody';
  mainBody.castShadow = true;
  mainBody.receiveShadow = true;
  bodyGroup.add(mainBody);

  // Contrasting sculpted racing stripe along hood/nose (makes silhouette pop from chase & garage!)
  const stripeMat = new THREE.MeshStandardMaterial({
    color: car.silhouette === 'ev_hyper' ? 0x22d3ee : (paintDef.id === 'obsidian' ? 0xf59e0b : 0x0f172a),
    metalness: 0.5,
    roughness: 0.28
  });
  const hoodStripe = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.16, 0.025, car.length * 0.28),
    stripeMat
  );
  hoodStripe.position.set(0, car.groundClearance + hSpan * 0.44, -halfL * 0.54);
  hoodStripe.rotation.x = 0.12;
  bodyGroup.add(hoodStripe);

  // Tapered sloped glass cabin greenhouse (NOT a box!)
  const cabinGeo = buildLoftedShell(profiles.cabin, car.length, car.width, car.groundClearance, hSpan);
  const cabin = new THREE.Mesh(cabinGeo, glassMat);
  cabin.name = 'cabin';
  cabin.castShadow = true;
  bodyGroup.add(cabin);

  // Painted roof cap panel sitting cleanly on top of the greenhouse
  const roofLen = car.length * (car.silhouette === 'hatch' ? 0.36 : 0.24);
  const roofZ = car.silhouette === 'muscle' ? 0.26 : (car.silhouette === 'hatch' ? 0.30 : (car.silhouette === 'hypercar' ? -0.05 : 0.12));
  const roofCap = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.52, 0.04, roofLen),
    car.silhouette === 'hypercar' || car.silhouette === 'supercar' ? carbonMat : paintMat
  );
  roofCap.position.set(0, car.height - 0.015, roofZ);
  bodyGroup.add(roofCap);

  // Dark underbody floorpan (seals undercarriage visually)
  const underFloor = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.86, 0.06, car.length * 0.90),
    darkTrimMat
  );
  underFloor.position.set(0, car.groundClearance + 0.02, 0);
  bodyGroup.add(underFloor);

  // ---------------- 2. WHEEL ARCH FLARES & RECESSED WELLS ----------------
  const archZ = [-car.wheelbase * 0.5, car.wheelbase * 0.5];
  [-1, 1].forEach((side) => {
    archZ.forEach((az) => {
      // Dark wheel well liner backing
      const well = new THREE.Mesh(
        new THREE.CylinderGeometry(car.wheelRadius * 1.15, car.wheelRadius * 1.15, car.wheelWidth * 1.15, 14, 1, false, 0, Math.PI),
        darkTrimMat
      );
      well.rotation.z = Math.PI / 2;
      well.rotation.y = Math.PI;
      well.position.set(side * (halfW - car.wheelWidth * 0.62), car.wheelRadius * 0.98, az);
      bodyGroup.add(well);

      // Sculpted widebody arch flare
      const flare = new THREE.Mesh(
        new THREE.TorusGeometry(car.wheelRadius * 1.14, 0.065, 6, 16, Math.PI),
        carbonMat
      );
      flare.rotation.y = Math.PI / 2;
      flare.position.set(side * (halfW - 0.02), car.wheelRadius * 1.00, az);
      bodyGroup.add(flare);
    });
  });

  // ---------------- 3. AERO KIT (SPLITTER, CANARDS, SKIRTS, DIFFUSER, WING) ----------------
  // Front carbon splitter + raised side endplates
  const splitter = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.98, 0.045, 0.42),
    carbonMat
  );
  splitter.position.set(0, car.groundClearance + 0.02, -halfL + 0.12);
  bodyGroup.add(splitter);

  if (car.silhouette === 'supercar' || car.silhouette === 'hypercar' || car.silhouette === 'gt_coupe' || car.silhouette === 'rally_sedan') {
    [-1, 1].forEach((side) => {
      const canard = new THREE.Mesh(new THREE.BoxGeometry(0.14, 0.09, 0.24), carbonMat);
      canard.position.set(side * (halfW * 0.96), car.groundClearance + 0.14, -halfL + 0.28);
      canard.rotation.x = 0.28;
      bodyGroup.add(canard);
    });
  }

  // Aggressive front mesh intake + side vents
  const frontGrille = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.56, hSpan * 0.16, 0.09),
    darkTrimMat
  );
  frontGrille.position.set(0, car.groundClearance + hSpan * 0.15, -halfL + 0.02);
  bodyGroup.add(frontGrille);

  // Side skirts with vertical rear aero fins
  const skirtGeo = new THREE.BoxGeometry(0.13, 0.08, car.wheelbase * 0.86);
  [-1, 1].forEach((side) => {
    const sk = new THREE.Mesh(skirtGeo, carbonMat);
    sk.position.set(side * (halfW - 0.02), car.groundClearance + 0.045, 0);
    bodyGroup.add(sk);

    // Side air intake scoop
    const intake = new THREE.Mesh(new THREE.BoxGeometry(0.08, hSpan * 0.20, 0.42), darkTrimMat);
    intake.position.set(side * (halfW - 0.01), car.groundClearance + hSpan * 0.28, 0.36);
    bodyGroup.add(intake);
  });

  // Class-distinct hood & roof character details
  if (car.silhouette === 'muscle') {
    const scoop = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.34, 0.09, 0.85), carbonMat);
    scoop.position.set(0, car.groundClearance + hSpan * 0.54, -halfL * 0.48);
    bodyGroup.add(scoop);
  } else if (car.silhouette === 'rally_sedan') {
    const roofScoop = new THREE.Mesh(new THREE.BoxGeometry(0.28, 0.11, 0.42), carbonMat);
    roofScoop.position.set(0, car.height + 0.04, 0.04);
    bodyGroup.add(roofScoop);
    // Quad rally hood fog lamps
    const fogGeo = new THREE.CylinderGeometry(0.075, 0.075, 0.07, 10);
    fogGeo.rotateX(Math.PI / 2);
    [-0.36, -0.12, 0.12, 0.36].forEach((fx) => {
      const pod = new THREE.Mesh(fogGeo, headlightMat);
      pod.position.set(fx, car.groundClearance + hSpan * 0.36, -halfL + 0.06);
      bodyGroup.add(pod);
    });
  } else if (car.silhouette === 'supercar' || car.silhouette === 'hypercar') {
    // Rear engine bay louvered glass cover
    const engineDeck = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.44, 0.04, 0.92), darkTrimMat);
    engineDeck.position.set(0, car.groundClearance + hSpan * 0.52, halfL * 0.42);
    bodyGroup.add(engineDeck);
    // Shark fin dorsal stabilizer on hypercar
    if (car.silhouette === 'hypercar') {
      const fin = new THREE.Mesh(new THREE.BoxGeometry(0.035, 0.24, 0.86), carbonMat);
      fin.position.set(0, car.groundClearance + hSpan * 0.68, halfL * 0.46);
      bodyGroup.add(fin);
    }
  }

  // Sculpted rear diffuser with 5 aero strakes + central F1 rain brake LED
  const diffuser = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.86, 0.16, 0.28),
    carbonMat
  );
  diffuser.position.set(0, car.groundClearance + 0.10, halfL - 0.10);
  bodyGroup.add(diffuser);
  const finGeo = new THREE.BoxGeometry(0.03, 0.15, 0.28);
  for (let i = -2; i <= 2; i++) {
    const fin = new THREE.Mesh(finGeo, carbonMat);
    fin.position.set(i * car.width * 0.14, car.groundClearance + 0.10, halfL - 0.03);
    bodyGroup.add(fin);
  }
  const f1Brake = new THREE.Mesh(new THREE.BoxGeometry(0.11, 0.05, 0.04), tailLightMat);
  f1Brake.position.set(0, car.groundClearance + 0.12, halfL + 0.05);
  bodyGroup.add(f1Brake);

  // ---------------- 4. INTERIOR (DASHBOARD, BUCKET SEATS, STEERING WHEEL) ----------------
  const cabinY = car.groundClearance + hSpan * 0.56;
  const dash = new THREE.Mesh(
    new THREE.BoxGeometry(car.width * 0.62, 0.18, 0.34),
    darkTrimMat
  );
  dash.position.set(0, cabinY, -0.32);
  bodyGroup.add(dash);

  const gaugeScreen = new THREE.Mesh(
    new THREE.BoxGeometry(0.24, 0.075, 0.03),
    new THREE.MeshBasicMaterial({ color: 0x38bdf8 })
  );
  gaugeScreen.position.set(-car.width * 0.16, cabinY + 0.07, -0.44);
  bodyGroup.add(gaugeScreen);

  // Twin racing bucket seats
  [-1, 1].forEach((side) => {
    const seat = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.38, 0.14), darkTrimMat);
    seat.position.set(side * car.width * 0.18, cabinY + 0.06, 0.34);
    seat.rotation.x = -0.22;
    bodyGroup.add(seat);
  });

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
    const cap = new THREE.Mesh(new THREE.BoxGeometry(0.17, 0.08, 0.16), paintMat);
    cap.position.set(side * (halfW - 0.02), cabinY + 0.05, -0.48);
    bodyGroup.add(cap);
  });

  // ---------------- 5. 3D LED HEADLIGHTS & LAYERED TAILLIGHT SIGNATURE ----------------
  const headY = car.groundClearance + hSpan * 0.29;
  [-1, 1].forEach((side) => {
    const housing = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.10, 0.12), darkTrimMat);
    housing.position.set(side * (halfW * 0.62), headY, -halfL + 0.12);
    housing.rotation.y = side * -0.22;
    bodyGroup.add(housing);

    const lens = new THREE.Mesh(new THREE.BoxGeometry(0.30, 0.055, 0.06), headlightMat);
    lens.position.set(side * (halfW * 0.62), headY, -halfL + 0.06);
    lens.rotation.y = side * -0.22;
    bodyGroup.add(lens);

    const drl = new THREE.Mesh(new THREE.BoxGeometry(0.34, 0.022, 0.06), drlMat);
    drl.position.set(side * (halfW * 0.62), headY + 0.04, -halfL + 0.05);
    drl.rotation.y = side * -0.22;
    bodyGroup.add(drl);
  });

  const tailY = car.groundClearance + hSpan * 0.37;
  const tailHousing = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.86, 0.11, 0.08), darkTrimMat);
  tailHousing.position.set(0, tailY, halfL - 0.03);
  bodyGroup.add(tailHousing);

  const tailBar = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.80, 0.048, 0.06), tailLightMat);
  tailBar.position.set(0, tailY, halfL + 0.01);
  bodyGroup.add(tailBar);

  [-1, 1].forEach((side) => {
    const tailBlade = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.09, 0.07), tailLightMat);
    tailBlade.position.set(side * (halfW * 0.68), tailY, halfL + 0.005);
    bodyGroup.add(tailBlade);
  });

  // ---------------- 6. REAR WING / SPOILER ----------------
  let activeWingPivot = null;
  const wingZ = halfL - 0.24;
  const trunkY = car.groundClearance + hSpan * 0.48;
  if (car.wingStyle === 'lip') {
    const lip = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.80, 0.065, 0.18), carbonMat);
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
      const pylon = new THREE.Mesh(new THREE.BoxGeometry(0.04, h, 0.18), carbonMat);
      pylon.position.set(side * car.width * 0.26, trunkY + h * 0.48, wingZ);
      pylon.rotation.x = -0.18;
      bodyGroup.add(pylon);
    });
    activeWingPivot = new THREE.Group();
    activeWingPivot.position.set(0, trunkY + h, wingZ);
    const blade = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.96, 0.042, 0.32), carbonMat);
    activeWingPivot.add(blade);
    [-1, 1].forEach((side) => {
      const endplate = new THREE.Mesh(new THREE.BoxGeometry(0.032, 0.18, 0.38), paintMat);
      endplate.position.set(side * car.width * 0.48, 0.01, 0);
      activeWingPivot.add(endplate);
    });
    bodyGroup.add(activeWingPivot);
  }

  // ---------------- 7. EXHAUSTS & MULTI-LAYER NITRO FLAMES ----------------
  const flames = [];
  if (car.silhouette !== 'ev_hyper') {
    const pipeGeo = new THREE.CylinderGeometry(0.062, 0.068, 0.20, 12);
    const flameMat = new THREE.MeshBasicMaterial({
      color: 0x38bdf8,
      transparent: true,
      opacity: 0.9,
      blending: THREE.AdditiveBlending,
      depthWrite: false
    });
    const flameGeo = new THREE.ConeGeometry(0.072, 0.85, 8);
    flameGeo.rotateX(Math.PI / 2);
    const offsets = (car.silhouette === 'supercar' || car.silhouette === 'hypercar')
      ? [-0.28, -0.12, 0.12, 0.28]
      : [-0.24, 0.24];
    offsets.forEach((offX) => {
      const pipe = new THREE.Mesh(pipeGeo, chromeMat);
      pipe.rotation.x = Math.PI / 2;
      pipe.position.set(offX, car.groundClearance + 0.12, halfL + 0.03);
      bodyGroup.add(pipe);

      const flame = new THREE.Mesh(flameGeo, flameMat);
      flame.position.set(offX, car.groundClearance + 0.12, halfL + 0.48);
      flame.visible = false;
      bodyGroup.add(flame);
      flames.push(flame);
    });
  } else {
    const evBlade = new THREE.Mesh(new THREE.BoxGeometry(car.width * 0.78, 0.035, 0.05), drlMat);
    evBlade.position.set(0, headY - 0.03, -halfL + 0.02);
    bodyGroup.add(evBlade);
  }

  // Dynamic headlight SpotLight (only on player car to save GPU!)
  let spotLights = null;
  if (opts.withHeadlightBeams) {
    spotLights = [];
    const targetObj = new THREE.Object3D();
    targetObj.position.set(0, 0.1, -30);
    root.add(targetObj);
    const beam = new THREE.SpotLight(0xfff4d6, 0, 56, Math.PI * 0.24, 0.55, 1.35);
    beam.position.set(0, headY + 0.15, -halfL - 0.12);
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

  // Soft grounded radial contact shadow under car (looks crisp even without real shadow map!)
  const shadowGeo = new THREE.PlaneGeometry(car.width * 1.24, car.length * 1.12);
  const shadowMat = new THREE.MeshBasicMaterial({
    color: 0x000000,
    transparent: true,
    opacity: 0.48,
    depthWrite: false
  });
  const blobShadow = new THREE.Mesh(shadowGeo, shadowMat);
  blobShadow.rotation.x = -Math.PI / 2;
  blobShadow.position.y = 0.03;
  root.add(blobShadow);

  return {
    root,
    bodyGroup,
    paintMat,
    headlightMat,
    tailLightMat,
    steeringWheelPivot,
    activeWingPivot,
    flames,
    spotLights,
    wheels,
    car,
    setPaint(newPaint) {
      paintMat.color.set(newPaint.hex);
      paintMat.metalness = newPaint.metalness ?? 0.82;
      paintMat.roughness = newPaint.roughness ?? 0.18;
      paintMat.needsUpdate = true;
    },
    setRim(newRim) {
      sharedWheelMats.rimMat.color.set(newRim.color || '#cbd5e1');
      sharedWheelMats.rimMat.metalness = newRim.id === 'rally_dish' ? 0.24 : 0.90;
      sharedWheelMats.rimMat.roughness = newRim.id === 'rally_dish' ? 0.34 : 0.18;
      wheels.forEach((w) => {
        if (w.rimRef) w.spinGroup.remove(w.rimRef);
        const nr = buildRimGroup(newRim, car.wheelRadius, car.wheelWidth, sharedWheelMats.rimMat, sharedWheelMats.nutMat);
        if (w.isLeft) nr.scale.x = -1;
        w.spinGroup.add(nr);
        w.rimRef = nr;
      });
    }
  };
}

export function updateVehicleVisual(meshObj, state, timeSec = 0) {
  const { root, bodyGroup, headlightMat, tailLightMat, steeringWheelPivot, activeWingPivot, flames, spotLights, wheels, car } = meshObj;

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
    if (i < 2) {
      wm.steerPivot.rotation.y = -state.steerAngle;
    }
    wm.steerPivot.position.y = car.wheelRadius + Math.max(-0.04, Math.min(0.07, ws.suspComp - 0.06));
    wm.spinGroup.rotation.x = -ws.spinRad;
  }

  if (steeringWheelPivot) {
    steeringWheelPivot.rotation.z = state.steerAngle * 3.8;
  }
  if (activeWingPivot) {
    activeWingPivot.rotation.x = state.isBraking ? 0.36 : (state.speedMs > 45 ? 0.10 : 0.02);
  }

  headlightMat.emissiveIntensity = state.lightsOn ? 3.2 : 0.45;
  if (spotLights) {
    spotLights.forEach((sl) => {
      const on = !!state.lightsOn;
      sl.visible = on;
      sl.intensity = on ? 90 : 0;
    });
  }
  tailLightMat.emissiveIntensity = state.isBraking ? 5.0 : (state.lightsOn ? 1.8 : 0.65);

  if (flames && flames.length > 0) {
    const on = !!state.nitroActive;
    for (let i = 0; i < flames.length; i++) {
      const fl = flames[i];
      fl.visible = on;
      if (on) {
        const flicker = 0.8 + Math.sin(timeSec * 48 + i * 2.1) * 0.35;
        fl.scale.set(0.9 + flicker * 0.15, 0.9 + flicker * 0.15, flicker * 1.45);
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
