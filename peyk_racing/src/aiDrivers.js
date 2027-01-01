/**
 * PEYK RACING — Physics-Driven AI Driver Controller
 * Uses the exact same stepVehiclePhysics pipeline as human players.
 * Features:
 *  - Respects raised boulevard median on city_night (stays on right carriageway)
 *  - Distinct driver personalities (late-braker, smooth apex, defensive steady)
 *  - Overtaking & obstacle/rival avoidance
 *  - Occasional realistic minor mistakes
 *  - Mild, honest catch-up (+/-6% max) for exciting close races without rubber-banding cheats
 */

import { isMedianActiveAtT } from './worldValidator.js';

const AI_PERSONALITIES = [
  { id: 'apex', brakeMul: 1.03, laneBias: -0.18, aggro: 0.55, mistakeRate: 0.014 },
  { id: 'braker', brakeMul: 0.94, laneBias: 0.22, aggro: 0.85, mistakeRate: 0.025 },
  { id: 'steady', brakeMul: 1.08, laneBias: 0.0, aggro: 0.40, mistakeRate: 0.008 }
];

export function createAiBrain(difficulty, slotIndex = 0) {
  const persona = AI_PERSONALITIES[slotIndex % AI_PERSONALITIES.length];
  const baseOffset = ((slotIndex % 3) - 1) * 2.1;
  return {
    difficulty,
    persona,
    preferredLane: baseOffset,
    targetLane: baseOffset,
    laneTimer: 1.5 + slotIndex * 0.7,
    stuckTimer: 0,
    recoverTimer: 0,
    mistakeTimer: 0,
    mistakeBias: 0,
    randomPhase: slotIndex * 1.37
  };
}

function clampLaneSafe(track, tPos, desiredLane, carHalfW = 1.1) {
  const hasMedian = (track.medianWidth || 0) > 0.5 && isMedianActiveAtT(track, tPos);
  const outerMax = track.halfRoad - carHalfW - 0.65;
  if (hasMedian) {
    // Stay strictly in the right carriageway (+lateral) to avoid crashing into the raised median
    const innerMin = (track.medianHalf || 1.2) + carHalfW + 0.75;
    if (innerMin < outerMax) {
      return Math.max(innerMin, Math.min(outerMax, desiredLane > 0 ? desiredLane : (innerMin + outerMax) * 0.5));
    }
    return (track.medianHalf + track.halfRoad) * 0.5;
  }
  return Math.max(-outerMax, Math.min(outerMax, desiredLane));
}

export function computeAiInput(brain, vehicle, track, allVehicles, weatherGripMul = 1.0, dtSec = 1 / 60) {
  const diff = brain.difficulty;
  const persona = brain.persona || AI_PERSONALITIES[0];

  // Stuck recovery (reverse + turn out of wall or median)
  if (brain.recoverTimer > 0) {
    brain.recoverTimer -= dtSec;
    return {
      throttle: 0,
      brake: 0.9,
      steer: brain.preferredLane >= 0 ? -0.75 : 0.75,
      handbrake: 0,
      nitro: 0
    };
  }

  if (vehicle.speedMs < 2.2 && vehicle.throttleInput > 0.3) {
    brain.stuckTimer += dtSec;
    if (brain.stuckTimer > 1.7) {
      brain.stuckTimer = 0;
      brain.recoverTimer = 0.95;
      return { throttle: 0, brake: 0.9, steer: -0.7, handbrake: 0, nitro: 0 };
    }
  } else {
    brain.stuckTimer = Math.max(0, brain.stuckTimer - dtSec * 2);
  }

  // Occasional subtle human-like mistake (brief wide line)
  if (brain.mistakeTimer > 0) {
    brain.mistakeTimer -= dtSec;
  } else if (Math.random() < persona.mistakeRate * dtSec && vehicle.speedMs > 20) {
    brain.mistakeTimer = 0.85;
    brain.mistakeBias = (Math.random() > 0.5 ? 1 : -1) * 1.65;
  }

  // Mild, honest catch-up relative to human player (+/-6% cap)
  let catchupMul = 1.0;
  if (allVehicles) {
    for (let i = 0; i < allVehicles.length; i++) {
      const other = allVehicles[i];
      if (other && other.id === 'player') {
        const gap = other.totalProgress - vehicle.totalProgress;
        catchupMul = Math.max(0.94, Math.min(1.06, 1.0 + gap * 0.16));
        break;
      }
    }
  }

  // Lane weaving / overtaking
  brain.laneTimer -= dtSec;
  if (brain.laneTimer <= 0) {
    brain.laneTimer = 1.9 + Math.random() * 2.5;
    const raw = brain.preferredLane + persona.laneBias * 1.4 + (Math.random() - 0.5) * 3.0;
    brain.targetLane = clampLaneSafe(track, vehicle.splineT, raw, vehicle.car.width * 0.5);
  }

  let laneTarget = brain.targetLane + (brain.mistakeTimer > 0 ? brain.mistakeBias : 0);
  laneTarget = clampLaneSafe(track, vehicle.splineT, laneTarget, vehicle.car.width * 0.5);

  // Look ahead for rival cars and nudge lane to overtake cleanly
  const fwdX = -Math.sin(vehicle.yaw);
  const fwdZ = -Math.cos(vehicle.yaw);
  const rightX = Math.cos(vehicle.yaw);
  const rightZ = -Math.sin(vehicle.yaw);

  if (allVehicles) {
    for (let i = 0; i < allVehicles.length; i++) {
      const other = allVehicles[i];
      if (!other || other.id === vehicle.id || other.isGhost) continue;
      const dx = other.x - vehicle.x;
      const dz = other.z - vehicle.z;
      const dist = Math.hypot(dx, dz);
      if (dist < 17 && dist > 0.5) {
        const ahead = dx * fwdX + dz * fwdZ;
        const side = dx * rightX + dz * rightZ;
        if (ahead > 0.5 && ahead < 16 && Math.abs(side) < 3.6) {
          const avoidShift = side >= 0 ? -3.4 : 3.4;
          laneTarget = clampLaneSafe(track, vehicle.splineT, laneTarget + avoidShift, vehicle.car.width * 0.5);
        }
      }
    }
  }

  // Lookahead point along track (further at higher speed)
  const lookDist = Math.max(10, Math.min(34, 8.5 + vehicle.speedMs * 0.50));
  const lookT = ((vehicle.splineT + lookDist / track.totalLength) % 1 + 1) % 1;
  const aimSample = track.sampleAtT(lookT);
  laneTarget = clampLaneSafe(track, lookT, laneTarget, vehicle.car.width * 0.5);

  const tx = aimSample.x + aimSample.rx * laneTarget;
  const tz = aimSample.z + aimSample.rz * laneTarget;
  const dx = tx - vehicle.x;
  const dz = tz - vehicle.z;
  const desiredYaw = Math.atan2(-dx, -dz);

  let angleErr = desiredYaw - vehicle.yaw;
  while (angleErr > Math.PI) angleErr -= Math.PI * 2;
  while (angleErr < -Math.PI) angleErr += Math.PI * 2;

  const steerGain = 2.25 + diff.linePrecision * 0.9;
  const steer = Math.max(-1, Math.min(1, -angleErr * steerGain));

  // Predict safe corner speed from upcoming maximum curvature
  let maxCurv = Math.abs(aimSample.curvature);
  const checkDistances = [18, 34, 54, 78];
  for (let i = 0; i < checkDistances.length; i++) {
    const ct = (vehicle.splineT + checkDistances[i] / track.totalLength) % 1;
    const cs = track.sampleAtT(ct);
    const c = Math.abs(cs.curvature);
    if (c > maxCurv) maxCurv = c;
  }

  const grip = track.baseGrip * weatherGripMul * vehicle.car.tireGripMul * (vehicle.offroadFactor > 0.25 ? 0.72 : 1.0);
  const muEff = Math.max(0.45, grip * 0.88);
  const cornerSpeedMs = maxCurv > 0.002 ? Math.sqrt((muEff * 9.81) / maxCurv) : 110;
  const targetSpeedMs = Math.min(100, cornerSpeedMs * diff.brakeSafety * persona.brakeMul) * diff.skillMul * catchupMul;

  let throttle = 0;
  let brake = 0;
  let handbrake = 0;

  if (vehicle.speedMs > targetSpeedMs + 3.5) {
    brake = Math.min(1, (vehicle.speedMs - targetSpeedMs) / 13.5);
    throttle = 0;
  } else if (vehicle.speedMs > targetSpeedMs) {
    throttle = 0.22;
    brake = 0.12;
  } else {
    const steerPenalty = Math.max(0.44, 1 - Math.abs(angleErr) * 0.82);
    throttle = Math.min(1, (0.74 + diff.skillMul * 0.26) * steerPenalty);
  }

  // Subtle handbrake kick on ultra-tight dirt hairpins
  if (Math.abs(angleErr) > 0.85 && vehicle.speedMs > 18 && diff.skillMul > 0.82 && track.surface === 'dirt') {
    handbrake = 0.42;
  }

  // Nitro on straight open segments
  const nitro = (
    maxCurv < 0.0065 &&
    Math.abs(angleErr) < 0.12 &&
    vehicle.nitro > 34 &&
    vehicle.speedMs > 18 &&
    Math.sin(vehicle.totalProgress * 12 + brain.randomPhase) > (1 - (diff.nitroChance + persona.aggro * 0.15) * 1.35)
  ) ? 1 : 0;

  return { throttle, brake, steer, handbrake, nitro };
}
