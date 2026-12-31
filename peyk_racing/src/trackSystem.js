/**
 * PEYK RACING — Closed 3D Catmull-Rom Track System
 * Pure JS (zero DOM/Three.js dependency) so physics, AI, and Node tests share the exact same geometry.
 *
 * Coordinate convention (matches vehiclePhysics.js & Three.js):
 *  - +Y is up, right-handed
 *  - At yaw = 0, forward is (0, 0, -1), right is (1, 0, 0)
 *  - yaw = atan2(-tx, -tz)
 */

function catmullRom(p0, p1, p2, p3, t) {
  const t2 = t * t;
  const t3 = t2 * t;
  return 0.5 * (
    (2 * p1) +
    (-p0 + p2) * t +
    (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 +
    (-p0 + 3 * p1 - 3 * p2 + p3) * t3
  );
}

function evalClosedSpline(pts, u) {
  const n = pts.length;
  const wrapped = ((u % 1) + 1) % 1;
  const scaled = wrapped * n;
  const i1 = Math.floor(scaled) % n;
  const t = scaled - Math.floor(scaled);
  const i0 = (i1 - 1 + n) % n;
  const i2 = (i1 + 1) % n;
  const i3 = (i1 + 2) % n;
  const p0 = pts[i0], p1 = pts[i1], p2 = pts[i2], p3 = pts[i3];
  return {
    x: catmullRom(p0[0], p1[0], p2[0], p3[0], t),
    y: catmullRom(p0[1], p1[1], p2[1], p3[1], t),
    z: catmullRom(p0[2], p1[2], p2[2], p3[2], t)
  };
}

function inRange(t, range) {
  if (!range || range.length !== 2) return false;
  return t >= range[0] && t <= range[1];
}

export function buildTrackData(trackDef, numSamples = 280) {
  const pts = trackDef.controlPoints;

  // Step 1: high-density raw pass to build arc-length lookup table
  const rawCount = 1400;
  const raw = new Array(rawCount);
  const cumLen = new Float64Array(rawCount + 1);
  cumLen[0] = 0;

  for (let i = 0; i < rawCount; i++) {
    raw[i] = evalClosedSpline(pts, i / rawCount);
    if (i > 0) {
      const dx = raw[i].x - raw[i - 1].x;
      const dy = raw[i].y - raw[i - 1].y;
      const dz = raw[i].z - raw[i - 1].z;
      cumLen[i] = cumLen[i - 1] + Math.hypot(dx, dy, dz);
    }
  }
  const closeDx = raw[0].x - raw[rawCount - 1].x;
  const closeDy = raw[0].y - raw[rawCount - 1].y;
  const closeDz = raw[0].z - raw[rawCount - 1].z;
  const totalLength = cumLen[rawCount - 1] + Math.hypot(closeDx, closeDy, closeDz);
  cumLen[rawCount] = totalLength;

  // Helper to sample at exact arc-length s in [0, totalLength)
  function sampleAtArcLength(s) {
    const target = ((s % totalLength) + totalLength) % totalLength;
    let lo = 0;
    let hi = rawCount;
    while (lo < hi - 1) {
      const mid = (lo + hi) >> 1;
      if (cumLen[mid] <= target) lo = mid;
      else hi = mid;
    }
    const segLen = Math.max(1e-6, cumLen[lo + 1] - cumLen[lo]);
    const frac = (target - cumLen[lo]) / segLen;
    const u = (lo + frac) / rawCount;
    return evalClosedSpline(pts, u);
  }

  // Step 2: evenly spaced samples
  const samples = new Array(numSamples);
  for (let i = 0; i < numSamples; i++) {
    const s = (i / numSamples) * totalLength;
    const pos = sampleAtArcLength(s);
    samples[i] = {
      index: i,
      s,
      t: i / numSamples,
      x: pos.x,
      y: pos.y,
      z: pos.z,
      tx: 0, ty: 0, tz: -1,
      rx: 1, rz: 0,
      yaw: 0,
      pitch: 0,
      curvature: 0,
      isTunnel: inRange(i / numSamples, trackDef.tunnelRange),
      isBridge: inRange(i / numSamples, trackDef.bridgeRange)
    };
  }

  // Step 3: tangents, normals, yaw, pitch, signed horizontal curvature
  for (let i = 0; i < numSamples; i++) {
    const prev = samples[(i - 1 + numSamples) % numSamples];
    const next = samples[(i + 1) % numSamples];
    const dx = next.x - prev.x;
    const dy = next.y - prev.y;
    const dz = next.z - prev.z;
    const len = Math.max(1e-6, Math.hypot(dx, dy, dz));
    const tx = dx / len;
    const ty = dy / len;
    const tz = dz / len;
    const horizLen = Math.max(1e-6, Math.hypot(tx, tz));
    const htx = tx / horizLen;
    const htz = tz / horizLen;

    const sm = samples[i];
    sm.tx = tx;
    sm.ty = ty;
    sm.tz = tz;
    // right = tangent x up(0,1,0) => (-tz, 0, tx)
    sm.rx = -htz;
    sm.rz = htx;
    sm.yaw = Math.atan2(-htx, -htz);
    sm.pitch = Math.asin(Math.max(-0.45, Math.min(0.45, ty)));
  }

  // Compute curvature from forward yaw change
  const segArc = totalLength / numSamples;
  for (let i = 0; i < numSamples; i++) {
    const prev = samples[(i - 2 + numSamples) % numSamples];
    const next = samples[(i + 2) % numSamples];
    let dYaw = next.yaw - prev.yaw;
    while (dYaw > Math.PI) dYaw -= Math.PI * 2;
    while (dYaw < -Math.PI) dYaw += Math.PI * 2;
    samples[i].curvature = dYaw / (segArc * 4);
  }

  // Bounds for minimap projection
  let minX = Infinity, maxX = -Infinity, minZ = Infinity, maxZ = -Infinity, minY = Infinity, maxY = -Infinity;
  for (let i = 0; i < numSamples; i++) {
    const s = samples[i];
    if (s.x < minX) minX = s.x;
    if (s.x > maxX) maxX = s.x;
    if (s.z < minZ) minZ = s.z;
    if (s.z > maxZ) maxZ = s.z;
    if (s.y < minY) minY = s.y;
    if (s.y > maxY) maxY = s.y;
  }

  const halfRoad = trackDef.roadWidth * 0.5;
  const maxWallOffset = halfRoad + trackDef.shoulderWidth;
  const checkpoints = [0.25, 0.5, 0.75];

  return {
    def: trackDef,
    id: trackDef.id,
    name: trackDef.name,
    roadWidth: trackDef.roadWidth,
    shoulderWidth: trackDef.shoulderWidth,
    halfRoad,
    maxWallOffset,
    surface: trackDef.surface,
    baseGrip: trackDef.baseGrip,
    offroadGrip: trackDef.offroadGrip,
    waterLevel: trackDef.waterLevel ?? null,
    totalLength,
    segArc,
    numSamples,
    samples,
    checkpoints,
    bounds: { minX, maxX, minZ, maxZ, minY, maxY },
    sampleAtIndex(idx) {
      return samples[((idx % numSamples) + numSamples) % numSamples];
    },
    sampleAtT(t) {
      const wrapped = ((t % 1) + 1) % 1;
      const f = wrapped * numSamples;
      const i0 = Math.floor(f) % numSamples;
      const i1 = (i0 + 1) % numSamples;
      const a = f - Math.floor(f);
      const s0 = samples[i0];
      const s1 = samples[i1];
      let dYaw = s1.yaw - s0.yaw;
      while (dYaw > Math.PI) dYaw -= Math.PI * 2;
      while (dYaw < -Math.PI) dYaw += Math.PI * 2;
      return {
        x: s0.x + (s1.x - s0.x) * a,
        y: s0.y + (s1.y - s0.y) * a,
        z: s0.z + (s1.z - s0.z) * a,
        tx: s0.tx + (s1.tx - s0.tx) * a,
        ty: s0.ty + (s1.ty - s0.ty) * a,
        tz: s0.tz + (s1.tz - s0.tz) * a,
        rx: s0.rx + (s1.rx - s0.rx) * a,
        rz: s0.rz + (s1.rz - s0.rz) * a,
        yaw: s0.yaw + dYaw * a,
        pitch: s0.pitch + (s1.pitch - s0.pitch) * a,
        curvature: s0.curvature + (s1.curvature - s0.curvature) * a,
        t: wrapped,
        isTunnel: s0.isTunnel,
        isBridge: s0.isBridge
      };
    },
    sampleClosestPoint(x, z, hintIndex = -1) {
      let bestIdx = 0;
      let bestDistSq = Infinity;

      if (hintIndex >= 0 && hintIndex < numSamples) {
        const window = 18;
        for (let off = -window; off <= window; off++) {
          const i = (hintIndex + off + numSamples) % numSamples;
          const s = samples[i];
          const dx = x - s.x;
          const dz = z - s.z;
          const dSq = dx * dx + dz * dz;
          if (dSq < bestDistSq) {
            bestDistSq = dSq;
            bestIdx = i;
          }
        }
      }

      // Full fallback if far away or no hint
      if (bestDistSq > 900) {
        for (let i = 0; i < numSamples; i++) {
          const s = samples[i];
          const dx = x - s.x;
          const dz = z - s.z;
          const dSq = dx * dx + dz * dz;
          if (dSq < bestDistSq) {
            bestDistSq = dSq;
            bestIdx = i;
          }
        }
      }

      const sm = samples[bestIdx];
      const next = samples[(bestIdx + 1) % numSamples];
      const dx = x - sm.x;
      const dz = z - sm.z;
      // Lateral signed offset along right vector (+ right, - left)
      const lateral = dx * sm.rx + dz * sm.rz;
      const along = dx * sm.tx + dz * sm.tz;
      const frac = Math.max(-0.5, Math.min(0.5, along / Math.max(1e-4, segArc)));
      const refinedT = ((bestIdx + frac) / numSamples + 1) % 1;
      const interpY = sm.y + (next.y - sm.y) * Math.max(0, frac);

      return {
        index: bestIdx,
        t: refinedT,
        y: interpY,
        lateral,
        distSq: bestDistSq,
        sample: sm,
        onRoad: Math.abs(lateral) <= halfRoad,
        offroadFactor: Math.max(0, Math.min(1, (Math.abs(lateral) - halfRoad) / Math.max(0.5, trackDef.shoulderWidth))),
        surfaceType: Math.abs(lateral) <= halfRoad ? trackDef.surface : (trackDef.surface === 'dirt' ? 'dirt' : 'grass'),
        surfaceGrip: Math.abs(lateral) <= halfRoad ? trackDef.baseGrip : trackDef.offroadGrip
      };
    },
    getStartGridPose(slotIndex = 0, totalCars = 4) {
      // Staggered 2-column grid behind start line (t wrapping backward from 0.992)
      const row = Math.floor(slotIndex / 2);
      const col = slotIndex % 2;
      const distBehind = 8 + row * 9.5;
      const tPos = ((1 - distBehind / totalLength) % 1 + 1) % 1;
      const sm = this.sampleAtT(tPos);
      const laneSep = Math.min(3.4, halfRoad * 0.48);
      const lateral = totalCars === 1 ? 0 : (col === 0 ? -laneSep : laneSep);
      return {
        x: sm.x + sm.rx * lateral,
        y: sm.y,
        z: sm.z + sm.rz * lateral,
        yaw: sm.yaw,
        pitch: sm.pitch,
        t: tPos
      };
    },
    /**
     * Evaluate track height at arbitrary XZ (used for terrain blending outside road)
     */
    getElevationInfo(x, z) {
      const c = this.sampleClosestPoint(x, z, -1);
      return { y: c.y, dist: Math.sqrt(c.distSq), lateral: c.lateral, isBridge: c.sample.isBridge, isTunnel: c.sample.isTunnel };
    }
  };
}

/**
 * Updates vehicle elevation, slope pitch, guardrail collision, offroad grip,
 * checkpoint/lap progression, and wrong-way detection.
 * Returns { surfaceType, surfaceGrip, impactImpulse, lapCompleted, raceFinished }.
 */
export function updateVehicleOnTrack(track, state, totalLaps, raceTimeMs, weatherGripMul = 1.0) {
  const hint = state._trackIdx !== undefined ? state._trackIdx : Math.floor((state.splineT || 0) * track.numSamples);
  const info = track.sampleClosestPoint(state.x, state.z, hint);
  state._trackIdx = info.index;

  const prevT = state.splineT || 0;
  const newT = info.t;

  // Update elevation & road pitch
  state.y = info.y;
  const fwdX = -Math.sin(state.yaw);
  const fwdZ = -Math.cos(state.yaw);
  const headingDot = fwdX * info.sample.tx + fwdZ * info.sample.tz;
  state.terrainPitch = info.sample.pitch * headingDot;
  state.offroadFactor = info.offroadFactor;
  state.surfaceType = info.surfaceType;
  state.wrongWay = state.speedMs > 3.5 && headingDot < -0.45 && state.engineState.gear >= 1;

  // Guardrail / track wall boundary collision
  let impactImpulse = 0;
  const maxLat = track.maxWallOffset - state.car.width * 0.42;
  if (Math.abs(info.lateral) > maxLat) {
    const sign = info.lateral > 0 ? 1 : -1;
    const excess = Math.abs(info.lateral) - maxLat;
    // Push cleanly back inside barrier
    state.x -= info.sample.rx * sign * excess;
    state.z -= info.sample.rz * sign * excess;

    // Velocity along outward normal
    const vn = state.vx * info.sample.rx * sign + state.vz * info.sample.rz * sign;
    if (vn > 0) {
      const restitution = vn > 2.0 ? 0.22 : 0.08;
      state.vx -= (1 + restitution) * vn * info.sample.rx * sign;
      state.vz -= (1 + restitution) * vn * info.sample.rz * sign;
      // Gentle tangential scrape friction (avoids harsh sticky-wall snagging across substeps)
      if (vn > 1.2) {
        const scrub = Math.max(0.955, 1 - Math.min(0.045, vn * 0.0045));
        state.vx *= scrub;
        state.vz *= scrub;
      }
      impactImpulse = vn;
      if (vn > 2.4) {
        state.damage = Math.min(100, state.damage + Math.min(8, vn * 0.35));
        state.lastImpactImpulse = Math.max(state.lastImpactImpulse, vn);
      }
    }
  }

  // Checkpoint & lap progression (prevents reverse-crossing cheats)
  let lapCompleted = false;
  let raceFinished = false;
  if (!state.finished) {
    const cpIdx = state.maxCheckpoint;
    if (cpIdx === 0 && newT > 0.18 && newT < 0.45) state.maxCheckpoint = 1;
    else if (cpIdx === 1 && newT > 0.45 && newT < 0.70) state.maxCheckpoint = 2;
    else if (cpIdx === 2 && newT > 0.70 && newT < 0.95) state.maxCheckpoint = 3;

    // Crossed start/finish line forward (from >0.85 to <0.15) with all 3 checkpoints cleared
    if (prevT > 0.85 && newT < 0.15 && state.maxCheckpoint === 3) {
      const lapDuration = Math.max(1000, raceTimeMs - (state.lapStartMs || 0));
      if (state.bestLapMs === 0 || lapDuration < state.bestLapMs) {
        state.bestLapMs = lapDuration;
      }
      state.lapStartMs = raceTimeMs;
      state.maxCheckpoint = 0;
      lapCompleted = true;

      if (totalLaps > 0 && state.lap >= totalLaps) {
        state.finished = true;
        state.finishTimeMs = raceTimeMs;
        raceFinished = true;
      } else {
        state.lap += 1;
      }
    }
  }

  state.splineT = newT;
  // Continuous monotonic progress for rankings (handles start grid behind finish line t > 0.9)
  const effectiveT = (state.lap === 1 && state.maxCheckpoint === 0 && newT > 0.82) ? (newT - 1) : newT;
  state.totalProgress = state.finished
    ? (totalLaps + 1 + Math.max(0, 1 - state.finishTimeMs / 1e7))
    : ((state.lap - 1) + effectiveT);

  return {
    surfaceType: info.surfaceType,
    surfaceGrip: info.surfaceGrip,
    weatherGripMul,
    impactImpulse,
    lapCompleted,
    raceFinished,
    isTunnel: info.sample.isTunnel,
    isBridge: info.sample.isBridge
  };
}
