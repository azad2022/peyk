/**
 * PEYK RACING — Physics-Driven AI Driver Controller
 * Uses the exact same stepVehiclePhysics pipeline as human players.
 * Reads upcoming spline curvature to brake realistically, chooses overtaking lanes,
 * avoids rival cars, triggers nitro on straights, and recovers if stuck.
 */

export function createAiBrain(difficulty, slotIndex = 0) {
  const baseOffset = ((slotIndex % 3) - 1) * 2.2;
  return {
    difficulty,
    preferredLane: baseOffset,
    targetLane: baseOffset,
    laneTimer: 1.5 + slotIndex * 0.7,
    stuckTimer: 0,
    recoverTimer: 0,
    randomPhase: slotIndex * 1.37
  };
}

export function computeAiInput(brain, vehicle, track, allVehicles, weatherGripMul = 1.0, dtSec = 1 / 60) {
  const diff = brain.difficulty;

  // Stuck recovery (reverse + turn out of wall)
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
    if (brain.stuckTimer > 1.8) {
      brain.stuckTimer = 0;
      brain.recoverTimer = 1.05;
      return { throttle: 0, brake: 0.9, steer: -0.7, handbrake: 0, nitro: 0 };
    }
  } else {
    brain.stuckTimer = Math.max(0, brain.stuckTimer - dtSec * 2);
  }

  // Lane weaving / overtaking
  brain.laneTimer -= dtSec;
  if (brain.laneTimer <= 0) {
    brain.laneTimer = 2.0 + Math.random() * 2.8;
    const maxLane = track.halfRoad * 0.58;
    brain.targetLane = brain.preferredLane + (Math.random() - 0.5) * 3.2;
    brain.targetLane = Math.max(-maxLane, Math.min(maxLane, brain.targetLane));
  }

  // Look ahead for rival cars and nudge lane to overtake
  let laneTarget = brain.targetLane;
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
      if (dist < 16 && dist > 0.5) {
        const ahead = dx * fwdX + dz * fwdZ;
        const side = dx * rightX + dz * rightZ;
        if (ahead > 0.5 && ahead < 15 && Math.abs(side) < 3.6) {
          const avoidShift = side >= 0 ? -3.4 : 3.4;
          const maxLane = track.halfRoad * 0.65;
          laneTarget = Math.max(-maxLane, Math.min(maxLane, laneTarget + avoidShift));
        }
      }
    }
  }

  // Lookahead point along track (further at higher speed)
  const lookDist = Math.max(11, Math.min(36, 9 + vehicle.speedMs * 0.52));
  const lookT = ((vehicle.splineT + lookDist / track.totalLength) % 1 + 1) % 1;
  const aimSample = track.sampleAtT(lookT);

  const tx = aimSample.x + aimSample.rx * laneTarget;
  const tz = aimSample.z + aimSample.rz * laneTarget;
  const dx = tx - vehicle.x;
  const dz = tz - vehicle.z;
  const desiredYaw = Math.atan2(-dx, -dz);

  let angleErr = desiredYaw - vehicle.yaw;
  while (angleErr > Math.PI) angleErr -= Math.PI * 2;
  while (angleErr < -Math.PI) angleErr += Math.PI * 2;

  // Note: steerIn > 0 turns RIGHT (decreases yaw), steerIn < 0 turns LEFT (increases yaw)
  const steerGain = 2.15 + diff.linePrecision * 0.9;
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
  const targetSpeedMs = Math.min(100, cornerSpeedMs * diff.brakeSafety) * diff.skillMul;

  let throttle = 0;
  let brake = 0;
  let handbrake = 0;

  if (vehicle.speedMs > targetSpeedMs + 3.5) {
    brake = Math.min(1, (vehicle.speedMs - targetSpeedMs) / 14);
    throttle = 0;
  } else if (vehicle.speedMs > targetSpeedMs) {
    throttle = 0.22;
    brake = 0.12;
  } else {
    // Ease throttle during very sharp steering
    const steerPenalty = Math.max(0.42, 1 - Math.abs(angleErr) * 0.85);
    throttle = Math.min(1, (0.72 + diff.skillMul * 0.28) * steerPenalty);
  }

  // Subtle handbrake kick on ultra-tight hairpins for pro/medium rally feel
  if (Math.abs(angleErr) > 0.85 && vehicle.speedMs > 18 && diff.skillMul > 0.82 && track.surface === 'dirt') {
    handbrake = 0.45;
  }

  // Nitro on straight open segments
  const nitro = (
    maxCurv < 0.0065 &&
    Math.abs(angleErr) < 0.12 &&
    vehicle.nitro > 35 &&
    vehicle.speedMs > 18 &&
    Math.sin(vehicle.totalProgress * 12 + brain.randomPhase) > (1 - diff.nitroChance * 1.4)
  ) ? 1 : 0;

  return { throttle, brake, steer, handbrake, nitro };
}
