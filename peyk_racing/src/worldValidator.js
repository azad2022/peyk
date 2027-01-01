/**
 * PEYK RACING — Deterministic Seeded World Validator, Terrain Heightfield & Layout Generator
 * Pure JS (zero DOM/Three.js dependency) shared by environmentBuilder, cameraSystem, physics, and Node tests.
 */

export function mulberry32(seed) {
  let a = seed >>> 0;
  return function () {
    a |= 0;
    a = (a + 0x6D2B79F5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

export function hashString(str) {
  let h = 2166136261 >>> 0;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619) >>> 0;
  }
  return h >>> 0;
}

/**
 * Returns true if the track has a solid raised boulevard median at normalized spline coordinate t.
 */
export function isMedianActiveAtT(track, t) {
  const mw = track.medianWidth || 0;
  if (mw <= 0.1) return false;
  const wt = ((t % 1) + 1) % 1;
  const sample = track.sampleAtT(wt);
  if (sample.isTunnel || sample.isBridge) return false;
  const openings = track.medianOpenings || [];
  for (let i = 0; i < openings.length; i++) {
    const [a, b] = openings[i];
    if (a <= b) {
      if (wt >= a && wt <= b) return false;
    } else {
      if (wt >= a || wt <= b) return false;
    }
  }
  return true;
}

/**
 * Fast exact closest distance to ALL track samples (never misses a switchback).
 */
export function exactMinTrackDistInfo(samples, x, z) {
  const n = samples.length;
  let bestSq = Infinity;
  let bestIdx = 0;
  for (let i = 0; i < n; i++) {
    const s = samples[i];
    const dx = x - s.x;
    const dz = z - s.z;
    const d2 = dx * dx + dz * dz;
    if (d2 < bestSq) {
      bestSq = d2;
      bestIdx = i;
    }
  }
  return { idx: bestIdx, sample: samples[bestIdx], distSq: bestSq, dist: Math.sqrt(bestSq) };
}

/**
 * Checks if a circle (x, z, radius) clears EVERY track sample's road + shoulder + margin.
 */
export function circleClearsAllRoadSegments(track, x, z, propRadius, extraMargin = 1.5) {
  const samples = track.samples;
  const n = samples.length;
  const minCenterDist = track.maxWallOffset + propRadius + extraMargin;
  const minSq = minCenterDist * minCenterDist;
  for (let i = 0; i < n; i++) {
    const s = samples[i];
    const dx = x - s.x;
    const dz = z - s.z;
    if (dx * dx + dz * dz < minSq) return false;
  }
  return true;
}

/**
 * Shared terrain elevation function.
 * Guarantees terrain is ALWAYS strictly below every nearby road segment (zero piercing/floating on slopes/switchbacks).
 */
export function sampleTerrainHeight(track, x, z) {
  const samples = track.samples;
  const n = samples.length;
  const maxWall = track.maxWallOffset;
  const innerClear = maxWall + 3.2; // embankment skirt spans out to here
  const blendSpan = track.id === 'city_night' ? 14 : (track.id === 'desert_rally' ? 42 : 48);
  const influenceR = innerClear + blendSpan;
  const influenceSq = influenceR * influenceR;

  let closestDistSq = Infinity;
  let closestSample = samples[0];
  let ceiling = Infinity;
  let anyNear = false;
  let nearBridge = false;

  for (let i = 0; i < n; i++) {
    const s = samples[i];
    const dx = x - s.x;
    const dz = z - s.z;
    const d2 = dx * dx + dz * dz;
    if (d2 < closestDistSq) {
      closestDistSq = d2;
      closestSample = s;
    }
    if (d2 < influenceSq) {
      anyNear = true;
      const d = Math.sqrt(d2);
      if (s.isBridge && d < maxWall + 26) nearBridge = true;
      // Strict road-under-surface ceiling inside innerClear; gently relaxes outside innerClear
      const safeRoadUnder = s.y - (s.isBridge ? 9.5 : 0.65);
      if (d <= innerClear) {
        if (safeRoadUnder < ceiling) ceiling = safeRoadUnder;
      } else {
        const u = Math.min(1, (d - innerClear) / blendSpan);
        const relax = u * u * (track.id === 'mountain' ? 28 : (track.id === 'desert_rally' ? 18 : 12));
        const lim = safeRoadUnder + relax;
        if (lim < ceiling) ceiling = lim;
      }
    }
  }

  const dist = Math.sqrt(closestDistSq);
  let h = closestSample.y - 0.85;

  if (track.id === 'mountain') {
    const ridge1 = Math.sin(x * 0.0105) * Math.cos(z * 0.0098) * 34;
    const ridge2 = Math.sin((x * 0.7 + z * 0.8) * 0.0065) * 26;
    const crag = Math.sin(x * 0.024 - z * 0.019) * 9;
    const macroRise = Math.max(0, (dist - innerClear) / 115);
    const farRise = Math.max(0, (dist - 120) / 160);
    h = closestSample.y - 1.2 + (ridge1 + ridge2 + crag + 14) * Math.min(1, macroRise * 1.15) + farRise * farRise * 58;
    h = Math.min(165, h);
    if (nearBridge) h = Math.min(h, closestSample.y - 10.5);
  } else if (track.id === 'coastal') {
    const waterLine = track.waterLevel ?? -2.2;
    const seaDist = Math.max(x - 215, -z - 225);
    if (seaDist > 22) {
      const drop = Math.min(1, (seaDist - 22) / 55);
      h = (closestSample.y - 0.9) * (1 - drop) + (waterLine - 3.6) * drop;
    } else if (dist < innerClear) {
      h = closestSample.y - 0.85;
    } else {
      const u = Math.min(1, (dist - innerClear) / 85);
      const hill = (Math.sin(x * 0.012) * Math.cos(z * 0.011) + 0.7) * 18;
      h = closestSample.y - 0.9 + Math.pow(u, 1.35) * (12 + hill * 0.65);
      if (seaDist > -30) {
        const beach = Math.max(0, Math.min(1, (seaDist + 30) / 52));
        h = h * (1 - beach) + (waterLine + 0.9) * beach;
      }
    }
    if (nearBridge) h = Math.min(h, waterLine - 3.8);
  } else if (track.id === 'desert_rally') {
    const dune1 = Math.sin(x * 0.013) * Math.cos(z * 0.012) * 19;
    const dune2 = Math.sin(x * 0.026 + z * 0.014) * 8.5;
    const blend = Math.min(1, Math.max(0, (dist - innerClear) / 40));
    h = closestSample.y - 0.85 + (dune1 + dune2 + 3) * blend;
    if (nearBridge) h = Math.min(h, closestSample.y - 7.5);
  } else {
    // city_night: flat urban basin cleanly under road & sidewalk
    h = -0.58;
  }

  if (anyNear && h > ceiling) {
    h = ceiling;
  }
  return h;
}

/**
 * Single footprint-aware PlacementValidator with spatial hash grid for O(1) prop-to-prop checks.
 */
export class PlacementValidator {
  constructor(track, cellSize = 24) {
    this.track = track;
    this.cellSize = cellSize;
    this.grid = new Map();
    this.placed = [];
  }

  _key(cx, cz) {
    return `${cx},${cz}`;
  }

  canPlace(x, z, radius, extraRoadMargin = 1.6) {
    if (!circleClearsAllRoadSegments(this.track, x, z, radius, extraRoadMargin)) {
      return false;
    }
    const cs = this.cellSize;
    const cx = Math.floor(x / cs);
    const cz = Math.floor(z / cs);
    const range = Math.ceil((radius + 32) / cs);
    for (let dx = -range; dx <= range; dx++) {
      for (let dz = -range; dz <= range; dz++) {
        const list = this.grid.get(this._key(cx + dx, cz + dz));
        if (!list) continue;
        for (let i = 0; i < list.length; i++) {
          const p = list[i];
          const minD = radius + p.r;
          const ddx = x - p.x;
          const ddz = z - p.z;
          if (ddx * ddx + ddz * ddz < minD * minD) return false;
        }
      }
    }
    return true;
  }

  register(x, z, radius, kind = 'prop') {
    const entry = { x, z, r: radius, kind };
    this.placed.push(entry);
    const cs = this.cellSize;
    const k = this._key(Math.floor(x / cs), Math.floor(z / cs));
    let list = this.grid.get(k);
    if (!list) {
      list = [];
      this.grid.set(k, list);
    }
    list.push(entry);
    return entry;
  }
}

/**
 * Generates a 100% deterministic, validated world layout for any track & quality tier.
 * Guarantees:
 *  - Zero trees/rocks/buildings/kaluts/houses overlap ANY track segment (checked by full half-diagonal radius).
 *  - Zero prop-to-prop overlaps.
 *  - Identical placements across all multiplayer peers using worldSeed.
 */
export function buildDeterministicWorldLayout(track, quality = 'medium', worldSeed = null) {
  const seed = worldSeed != null ? (worldSeed >>> 0) : (hashString(track.id) ^ 0x9E3779B9);
  const rand = mulberry32(seed);
  const propBudget = quality === 'low' ? 0.45 : (quality === 'high' ? 1.0 : 0.72);
  const validator = new PlacementValidator(track);
  const samples = track.samples;
  const n = samples.length;
  const maxWall = track.maxWallOffset;

  const layout = {
    seed,
    trees: [],
    grassTufts: [],
    rocks: [],
    kaluts: [],
    villageHouses: [],
    buildings: [], // modular city kit (houses, shops, mid-rise, towers)
    portProps: [], // coastal containers & cranes
    signs: [],
    medianTrees: [],
    medianLamps: [],
    obstacles: [] // solid colliders exported to track physics & camera clipper
  };

  // 1) Median trees & lamps (strictly inside boulevard median strip on city_night)
  if ((track.medianWidth || 0) > 0.5) {
    const step = quality === 'low' ? 6 : 4;
    for (let i = 0; i < n; i += step) {
      const s = samples[i];
      if (!isMedianActiveAtT(track, s.t)) continue;
      // Avoid very edge of median openings so players turning through openings have wide sightline
      if (!isMedianActiveAtT(track, s.t - 0.008) || !isMedianActiveAtT(track, s.t + 0.008)) continue;
      layout.medianLamps.push({ x: s.x, y: s.y, z: s.z, yaw: s.yaw });
      if ((i / step) % 2 === 1) {
        layout.medianTrees.push({ x: s.x, y: s.y, z: s.z, yaw: rand() * Math.PI * 2, scale: 0.72 + rand() * 0.25 });
      }
    }
  }

  // 2) Persian roadside directional / warning signs (strictly outside barrier)
  const signStep = Math.max(12, Math.round(n / 18));
  for (let i = 6; i < n; i += signStep) {
    const s = samples[i];
    if (s.isTunnel || s.isBridge) continue;
    const absCurv = Math.abs(s.curvature);
    const side = absCurv > 0.0045 ? (s.curvature > 0 ? -1 : 1) : ((i / signStep) % 2 === 0 ? 1 : -1);
    const sx = s.x + s.rx * side * (maxWall + 1.55);
    const sz = s.z + s.rz * side * (maxWall + 1.55);
    const kind = absCurv > 0.0055 ? 'turn' : (i % (signStep * 3) === 6 ? 'speed' : 'city');
    if (validator.canPlace(sx, sz, 1.0, 0.2)) {
      validator.register(sx, sz, 1.0, 'sign');
      layout.signs.push({ x: sx, y: s.y, z: sz, yaw: s.yaw + (side > 0 ? 0 : Math.PI), kind, side });
    }
  }

  // 3) Modular buildings for city_night (footprint half-diagonal strictly cleared!)
  if (track.id === 'city_night') {
    const targetB = Math.floor(92 * propBudget);
    const types = ['shop_low', 'apt_mid', 'apt_mid', 'office_tall', 'tower'];
    let tries = 0;
    while (layout.buildings.length < targetB && tries < targetB * 22) {
      tries++;
      const s = samples[Math.floor(rand() * n)];
      if (s.isTunnel) continue;
      const side = rand() > 0.5 ? 1 : -1;
      const type = types[Math.floor(rand() * types.length)];
      const w = type === 'shop_low' ? (10 + rand() * 5) : (type === 'apt_mid' ? (11 + rand() * 6) : (12 + rand() * 7));
      const d = type === 'shop_low' ? (9 + rand() * 4) : (type === 'apt_mid' ? (10 + rand() * 5) : (12 + rand() * 7));
      const floors = type === 'shop_low' ? (2 + Math.floor(rand() * 2))
        : (type === 'apt_mid' ? (4 + Math.floor(rand() * 4))
        : (type === 'office_tall' ? (8 + Math.floor(rand() * 5)) : (14 + Math.floor(rand() * 6))));
      const floorH = type === 'shop_low' ? 3.5 : 3.4;
      const h = floors * floorH;
      const halfDiag = Math.hypot(w * 0.5, d * 0.5);
      const dist = maxWall + 5.0 + halfDiag + rand() * 54;
      const bx = s.x + s.rx * side * dist;
      const bz = s.z + s.rz * side * dist;
      if (!validator.canPlace(bx, bz, halfDiag + 1.8, 3.2)) continue;
      validator.register(bx, bz, halfDiag + 1.2, 'building');
      const by = sampleTerrainHeight(track, bx, bz);
      const entry = {
        x: bx, y: by, z: bz, w, d, h, floors, type,
        yaw: s.yaw + (side > 0 ? Math.PI : 0),
        signIdx: Math.floor(rand() * 4),
        accentIdx: Math.floor(rand() * 4),
        wallIdx: Math.floor(rand() * 4),
        r: halfDiag
      };
      layout.buildings.push(entry);
      layout.obstacles.push({ x: bx, z: bz, r: halfDiag * 0.92, h, kind: 'building' });
    }
  }

  // 4) Alborz mountain village houses (2-3 floor stone/plaster houses with pitched roofs)
  if (track.id === 'mountain') {
    const targetV = Math.floor(28 * propBudget);
    let tries = 0;
    while (layout.villageHouses.length < targetV && tries < targetV * 24) {
      tries++;
      const s = samples[Math.floor(rand() * n)];
      if (s.isTunnel || s.isBridge) continue;
      const side = rand() > 0.5 ? 1 : -1;
      const w = 7.5 + rand() * 4.5;
      const d = 6.5 + rand() * 3.5;
      const floors = 1 + Math.floor(rand() * 3);
      const h = floors * 3.2;
      const halfDiag = Math.hypot(w * 0.5, d * 0.5);
      const dist = maxWall + 7.5 + halfDiag + rand() * 34;
      const hx = s.x + s.rx * side * dist;
      const hz = s.z + s.rz * side * dist;
      if (!validator.canPlace(hx, hz, halfDiag + 2.0, 4.0)) continue;
      const hy = sampleTerrainHeight(track, hx, hz);
      if (hy > s.y + 18 || hy < s.y - 12) continue;
      validator.register(hx, hz, halfDiag + 1.8, 'house');
      layout.villageHouses.push({
        x: hx, y: hy, z: hz, w, d, h, floors,
        yaw: s.yaw + (rand() - 0.5) * 0.45,
        wallIdx: Math.floor(rand() * 3)
      });
      layout.obstacles.push({ x: hx, z: hz, r: halfDiag * 0.9, h, kind: 'house' });
    }
  }

  // 5) Coastal port containers & cranes on land side
  if (track.id === 'coastal') {
    const targetP = Math.floor(22 * propBudget);
    let tries = 0;
    while (layout.portProps.length < targetP && tries < targetP * 20) {
      tries++;
      const s = samples[Math.floor(rand() * n)];
      if (s.isBridge) continue;
      const side = rand() > 0.5 ? 1 : -1;
      const dist = maxWall + 14 + rand() * 42;
      const px = s.x + s.rx * side * dist;
      const pz = s.z + s.rz * side * dist;
      const seaDist = Math.max(px - 215, -pz - 225);
      if (seaDist > 12) continue;
      const isCrane = layout.portProps.length % 5 === 0;
      const r = isCrane ? 7.5 : 4.8;
      if (!validator.canPlace(px, pz, r, 4.0)) continue;
      const py = sampleTerrainHeight(track, px, pz);
      if (py < (track.waterLevel ?? -2.2) + 0.3) continue;
      validator.register(px, pz, r, 'port');
      layout.portProps.push({
        x: px, y: py, z: pz, yaw: s.yaw,
        isCrane, colorIdx: Math.floor(rand() * 4)
      });
      layout.obstacles.push({ x: px, z: pz, r: r * 0.85, h: isCrane ? 22 : 6, kind: 'port' });
    }
  }

  // 6) Lut desert kalut formations (dramatic flat-topped eroded sandstone mesas)
  if (track.id === 'desert_rally') {
    const targetK = Math.floor(38 * propBudget);
    let tries = 0;
    while (layout.kaluts.length < targetK && tries < targetK * 22) {
      tries++;
      const s = samples[Math.floor(rand() * n)];
      if (s.isBridge) continue;
      const side = rand() > 0.5 ? 1 : -1;
      const rx = 10 + rand() * 18;
      const rz = 8 + rand() * 15;
      const h = 14 + rand() * 34;
      const footR = Math.hypot(rx * 0.55, rz * 0.55);
      const dist = maxWall + 12 + footR + rand() * 88;
      const kx = s.x + s.rx * side * dist;
      const kz = s.z + s.rz * side * dist;
      if (!validator.canPlace(kx, kz, footR + 3.0, 6.0)) continue;
      validator.register(kx, kz, footR + 2.0, 'kalut');
      const ky = sampleTerrainHeight(track, kx, kz);
      layout.kaluts.push({ x: kx, y: ky, z: kz, rx, rz, h, yaw: rand() * Math.PI });
      layout.obstacles.push({ x: kx, z: kz, r: footR * 0.82, h, kind: 'kalut' });
    }
  }

  // 7) Trees (Alborz pines, Gulf palms, sparse city/desert roadside trees)
  const treeTarget = track.id === 'mountain'
    ? Math.floor(240 * propBudget)
    : (track.id === 'coastal' ? Math.floor(170 * propBudget)
      : (track.id === 'city_night' ? Math.floor(48 * propBudget) : Math.floor(24 * propBudget)));
  let tTries = 0;
  while (layout.trees.length < treeTarget && tTries < treeTarget * 10) {
    tTries++;
    const s = samples[Math.floor(rand() * n)];
    if (s.isTunnel || s.isBridge) continue;
    const side = rand() > 0.5 ? 1 : -1;
    const sc = 0.78 + rand() * 0.78;
    const treeR = track.id === 'coastal' ? 2.4 * sc : 2.8 * sc;
    const dist = maxWall + 3.4 + treeR + rand() * (track.id === 'city_night' ? 8.0 : 68);
    const tx = s.x + s.rx * side * dist;
    const tz = s.z + s.rz * side * dist;
    if (track.id === 'coastal') {
      const seaDist = Math.max(tx - 215, -tz - 225);
      if (seaDist > 16) continue;
    }
    if (!validator.canPlace(tx, tz, treeR * 0.78, 2.0)) continue;
    const ty = sampleTerrainHeight(track, tx, tz);
    if (track.id === 'coastal' && ty < (track.waterLevel ?? -2.2) + 0.15) continue;
    validator.register(tx, tz, treeR * 0.72, 'tree');
    layout.trees.push({
      x: tx, y: ty, z: tz, scale: sc,
      yaw: rand() * Math.PI * 2,
      lean: track.id === 'coastal' ? (rand() - 0.5) * 0.24 : (rand() - 0.5) * 0.06,
      variant: Math.floor(rand() * 3)
    });
    layout.obstacles.push({ x: tx, z: tz, r: 0.65 * sc, h: 8 * sc, kind: 'tree' });
  }

  // 8) Rocks / boulders (mountain & desert)
  if (track.id === 'mountain' || track.id === 'desert_rally') {
    const rockTarget = Math.floor(110 * propBudget);
    let rTries = 0;
    while (layout.rocks.length < rockTarget && rTries < rockTarget * 10) {
      rTries++;
      const s = samples[Math.floor(rand() * n)];
      if (s.isTunnel || s.isBridge) continue;
      const side = rand() > 0.5 ? 1 : -1;
      const sx = 0.8 + rand() * 1.9;
      const sy = 0.6 + rand() * 1.6;
      const sz = 0.8 + rand() * 1.8;
      const rr = Math.max(sx, sz) * 2.1;
      const dist = maxWall + 2.8 + rr + rand() * 54;
      const rx = s.x + s.rx * side * dist;
      const rz = s.z + s.rz * side * dist;
      if (!validator.canPlace(rx, rz, rr, 1.8)) continue;
      validator.register(rx, rz, rr * 0.8, 'rock');
      const ry = sampleTerrainHeight(track, rx, rz);
      layout.rocks.push({ x: rx, y: ry, z: rz, sx, sy, sz, yaw: rand() * Math.PI * 2, tilt: rand() * 0.4 });
      layout.obstacles.push({ x: rx, z: rz, r: rr * 0.72, h: sy * 3, kind: 'rock' });
    }
  }

  // 9) Grass tufts near road edges (mountain, coastal, desert scrub)
  if (track.id !== 'city_night') {
    const tuftTarget = Math.floor((track.id === 'desert_rally' ? 120 : 210) * propBudget);
    for (let i = 0; i < tuftTarget; i++) {
      const s = samples[Math.floor(rand() * n)];
      if (s.isTunnel || s.isBridge) continue;
      const side = rand() > 0.5 ? 1 : -1;
      const dist = maxWall + 1.2 + rand() * 16;
      const gx = s.x + s.rx * side * dist;
      const gz = s.z + s.rz * side * dist;
      if (!circleClearsAllRoadSegments(track, gx, gz, 0.35, 0.8)) continue;
      const gy = sampleTerrainHeight(track, gx, gz);
      if (track.id === 'coastal' && gy < (track.waterLevel ?? -2.2) + 0.1) continue;
      layout.grassTufts.push({ x: gx, y: gy, z: gz, scale: 0.75 + rand() * 0.9, yaw: rand() * Math.PI * 2 });
    }
  }

  return layout;
}
