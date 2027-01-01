/**
 * PEYK RACING — Civilian Traffic Simulation & Near-Miss Combo System
 * Pure JS (zero DOM/Three.js dependency) so collision/lane rules can be verified in Node.
 */

import { isMedianActiveAtT, mulberry32 } from './worldValidator.js';

export const TRAFFIC_TYPES = [
  { id: 'sedan', length: 4.45, width: 1.84, height: 1.44, speedMul: 1.0, colors: [0xe2e8f0, 0x334155, 0x1d4ed8, 0xb91c1c, 0x0f766e, 0xd97706] },
  { id: 'suv', length: 4.78, width: 1.96, height: 1.72, speedMul: 0.90, colors: [0x1e293b, 0xf1f5f9, 0x475569, 0x3f6212, 0x7c2d12] },
  { id: 'van', length: 5.15, width: 2.02, height: 2.15, speedMul: 0.78, colors: [0xf8fafc, 0xfde68a, 0x94a3b8, 0x0284c7] }
];

function laneCenterFor(track, laneIdx, tPos) {
  const half = track.halfRoad;
  if ((track.medianWidth || 0) > 0.5) {
    // 4-lane boulevard: right carriageway (same direction as race: lanes 0,1), left carriageway (oncoming: lanes 2,3)
    const inner = track.medianHalf + 0.5;
    const outer = half - 1.5;
    const span = Math.max(2.6, outer - inner);
    if (laneIdx === 0) return inner + span * 0.28;
    if (laneIdx === 1) return inner + span * 0.76;
    if (laneIdx === 2) return -(inner + span * 0.28);
    return -(inner + span * 0.76);
  }
  // 2-lane road: right lane (same dir = +lane), left lane (oncoming = -lane)
  const sep = Math.min(half * 0.52, Math.max(2.6, half - 2.3));
  return laneIdx === 0 ? sep : -sep;
}

export function createTrafficSystem(track, count = 14, seed = 4242) {
  const rand = mulberry32(seed);
  const cars = [];
  const hasMedian = (track.medianWidth || 0) > 0.5;
  const laneCount = hasMedian ? 4 : 2;

  for (let i = 0; i < count; i++) {
    const type = TRAFFIC_TYPES[Math.floor(rand() * TRAFFIC_TYPES.length)];
    const color = type.colors[Math.floor(rand() * type.colors.length)];
    // Spread well away from player start grid (t in [0.06, 0.90])
    const tPos = 0.07 + ((i / count) * 0.82 + rand() * 0.03) % 0.84;
    const laneIdx = i % laneCount;
    const isOncoming = hasMedian ? laneIdx >= 2 : laneIdx === 1;
    const baseSpeed = (14 + rand() * 10) * type.speedMul;
    const sm = track.sampleAtT(tPos);
    const lat = laneCenterFor(track, laneIdx, tPos);
    const yaw = isOncoming ? sm.yaw + Math.PI : sm.yaw;
    cars.push({
      id: `tf_${i}`,
      type,
      color,
      t: tPos,
      laneIdx,
      lateral: lat,
      targetLateral: lat,
      dir: isOncoming ? -1 : 1,
      speedMs: baseSpeed,
      x: sm.x + sm.rx * lat,
      y: sm.y,
      z: sm.z + sm.rz * lat,
      yaw,
      pitch: isOncoming ? -sm.pitch : sm.pitch,
      nearMissCooldown: 0
    });
  }

  return {
    cars,
    combo: 0,
    comboTimer: 0,
    nearMissCount: 0,
    score: 0,
    lastEventText: '',
    lastEventTimer: 0,

    step(dtSec, playerState) {
      let impactImpulse = 0;
      let nearMissTriggered = false;
      let nearMissBonus = 0;

      if (this.comboTimer > 0) {
        this.comboTimer -= dtSec;
        if (this.comboTimer <= 0) this.combo = 0;
      }
      if (this.lastEventTimer > 0) this.lastEventTimer -= dtSec;

      for (let i = 0; i < this.cars.length; i++) {
        const c = this.cars[i];
        c.t = ((c.t + (c.dir * c.speedMs * dtSec) / track.totalLength) % 1 + 1) % 1;
        // Smoothly stay inside assigned lane (respects median on city_night!)
        const desiredLat = laneCenterFor(track, c.laneIdx, c.t);
        c.lateral += (desiredLat - c.lateral) * Math.min(1, dtSec * 4.5);
        if ((track.medianWidth || 0) > 0.5 && isMedianActiveAtT(track, c.t)) {
          const minLat = track.medianHalf + c.type.width * 0.6;
          if (Math.abs(c.lateral) < minLat) {
            c.lateral = (c.lateral >= 0 ? 1 : -1) * minLat;
          }
        }
        const sm = track.sampleAtT(c.t);
        c.x = sm.x + sm.rx * c.lateral;
        c.y = sm.y;
        c.z = sm.z + sm.rz * c.lateral;
        c.yaw = c.dir < 0 ? sm.yaw + Math.PI : sm.yaw;
        c.pitch = c.dir < 0 ? -sm.pitch : sm.pitch;

        if (c.nearMissCooldown > 0) c.nearMissCooldown -= dtSec;

        if (!playerState) continue;
        const dx = playerState.x - c.x;
        const dz = playerState.z - c.z;
        const dist = Math.hypot(dx, dz);
        const hitR = (playerState.car.width + c.type.width) * 0.52;
        const passR = hitR + 2.35;

        if (dist < hitR + 0.55) {
          // Solid collision with traffic vehicle!
          const d = Math.max(1e-4, dist);
          const nx = dx / d;
          const nz = dz / d;
          const pen = (hitR + 0.55) - d;
          playerState.x += nx * pen;
          playerState.z += nz * pen;
          const cVx = -Math.sin(c.yaw) * c.speedMs;
          const cVz = -Math.cos(c.yaw) * c.speedMs;
          const rvx = playerState.vx - cVx;
          const rvz = playerState.vz - cVz;
          const vn = rvx * nx + rvz * nz;
          if (vn < 0) {
            const rest = 0.34;
            playerState.vx -= (1 + rest) * vn * nx;
            playerState.vz -= (1 + rest) * vn * nz;
            const imp = Math.abs(vn);
            if (imp > impactImpulse) impactImpulse = imp;
            if (imp > 2.2) {
              playerState.damage = Math.min(100, playerState.damage + Math.min(18, imp * 0.72));
              playerState.lastImpactImpulse = Math.max(playerState.lastImpactImpulse, imp);
            }
          }
          // Reset combo on crash
          this.combo = 0;
          this.comboTimer = 0;
          c.nearMissCooldown = 2.0;
        } else if (dist < passR && c.nearMissCooldown <= 0 && playerState.speedMs > 16) {
          c.nearMissCooldown = 2.2;
          this.combo = Math.min(12, this.combo + 1);
          this.comboTimer = 3.8;
          this.nearMissCount += 1;
          const speedBonus = Math.round(playerState.speedMs * 2.2);
          const isOncomingBonus = c.dir < 0 ? 1.5 : 1.0;
          nearMissBonus = Math.round((100 + speedBonus) * this.combo * isOncomingBonus);
          this.score += nearMissBonus;
          playerState.nitro = Math.min(playerState.car.nitroCapacity, playerState.nitro + 12);
          nearMissTriggered = true;
          this.lastEventText = `${c.dir < 0 ? 'سبقت خطرناک!' : 'عبور نزدیک!'} ×${this.combo}  +${nearMissBonus}`;
          this.lastEventTimer = 1.6;
        }
      }

      if (playerState && playerState.speedMs > 10) {
        this.score += Math.round(playerState.speedMs * dtSec * 1.4);
      }

      return { impactImpulse, nearMissTriggered, nearMissBonus, combo: this.combo, score: this.score };
    }
  };
}
