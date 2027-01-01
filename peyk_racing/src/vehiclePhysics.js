/**
 * PEYK RACING — Fixed-Timestep (60Hz) 4-Wheel Vehicle Dynamics Engine
 *
 * Models:
 *  - Real chassis + engine mass & longitudinal weight distribution
 *  - Dynamic longitudinal & lateral weight transfer (squat, dive, body roll)
 *  - Per-wheel vertical spring/damper suspension travel
 *  - Pacejka-inspired combined-slip lateral & longitudinal tire forces
 *  - Surface friction (asphalt, wet_asphalt, dirt, grass/offroad) × weather rain factor
 *  - FWD / RWD / AWD differential torque split
 *  - Aerodynamic drag + front/rear downforce
 *  - Braking with ABS / lockup & handbrake rear lock for real drifting
 *  - Steering speed-sensitivity, understeer/oversteer, natural self-aligning
 *  - Car-to-car & track barrier impulse collisions with damage tracking
 */

import {
  computeEffectiveWeightDistFront,
  computeTotalMassKg,
  createEngineState,
  requestGearShift,
  stepEngine
} from './engineSystem.js';

export const PHYSICS_DT = 1 / 60; // 60Hz fixed timestep decoupled from render FPS (smooth on mobile)
const GRAVITY = 9.81;
const AIR_DENSITY = 1.225;

export function createVehicleState(car, engine, startPos, startYaw, id = 'player') {
  const massKg = computeTotalMassKg(car, engine);
  return {
    id,
    carId: car.id,
    engineId: engine.id,
    car,
    engine,
    massKg,
    weightDistFront: computeEffectiveWeightDistFront(car, engine),
    // Kinematics (world XZ ground plane + Y elevation)
    x: startPos.x,
    y: startPos.y,
    z: startPos.z,
    vx: 0,
    vy: 0,
    vz: 0,
    yaw: startYaw, // radians, 0 = facing -Z (standard Three.js forward)
    angularVelY: 0,
    // Body attitude (radians) driven by weight transfer & terrain pitch
    pitch: 0,
    roll: 0,
    pitchVel: 0,
    rollVel: 0,
    terrainPitch: 0,
    // Derived velocities in car local space (+forward, +right)
    speedMs: 0,
    forwardSpeedMs: 0,
    lateralSpeedMs: 0,
    accelLongG: 0,
    accelLatG: 0,
    // Steering & controls
    steerAngle: 0,
    throttleInput: 0,
    brakeInput: 0,
    handbrakeInput: 0,
    nitroInput: 0,
    // Nitro & health
    nitro: car.nitroCapacity,
    nitroActive: false,
    damage: 0, // 0..100
    // Per-wheel state: [FL, FR, RL, RR]
    wheels: [
      { spinRad: 0, omega: 0, suspComp: 0.08, slipRatio: 0, slipAngle: 0, loadN: 0, isSliding: false },
      { spinRad: 0, omega: 0, suspComp: 0.08, slipRatio: 0, slipAngle: 0, loadN: 0, isSliding: false },
      { spinRad: 0, omega: 0, suspComp: 0.08, slipRatio: 0, slipAngle: 0, loadN: 0, isSliding: false },
      { spinRad: 0, omega: 0, suspComp: 0.08, slipRatio: 0, slipAngle: 0, loadN: 0, isSliding: false }
    ],
    // Engine/gearbox state
    engineState: createEngineState(engine),
    // Telemetry / VFX hooks
    skidIntensity: 0,
    driftAngleDeg: 0,
    offroadFactor: 0,
    surfaceType: 'asphalt',
    lastImpactImpulse: 0,
    lightsOn: false,
    isBraking: false,
    isReversing: false,
    transmissionMode: 'auto',
    // Race progress fields (updated by trackSystem/raceManager)
    splineT: 0,
    lap: 1,
    maxCheckpoint: 0,
    totalProgress: 0,
    finished: false,
    finishTimeMs: 0,
    bestLapMs: 0,
    lapStartMs: 0,
    wrongWay: false,
    _wrongWayTimer: 0,
    _stuckTimer: 0,
    resetFlashTimer: 0,
    isGhost: false,
    collisionCooldown: 0
  };
}

/**
 * Pacejka-like simplified magic formula returning normalized force in [-1, 1]
 */
function tireMagicFormula(slip, stiffness = 9.5, peakShape = 1.38) {
  return Math.sin(peakShape * Math.atan(stiffness * slip / peakShape));
}

export function applyGearShiftInput(state, delta) {
  return requestGearShift(state.engineState, state.car, state.engine, state.engineState.gear + delta);
}

export function stepVehiclePhysics(state, input, environment, dtSec = PHYSICS_DT) {
  // Anti-tunneling safety: split large displacements into substeps (max 4)
  const moveDist = Math.hypot(state.vx, state.vz) * dtSec;
  if (moveDist > 1.2 && dtSec > 0.004) {
    const subCount = Math.min(4, Math.ceil(moveDist / 1.1));
    const subDt = dtSec / subCount;
    let lastOut = null;
    for (let s = 0; s < subCount; s++) {
      lastOut = _stepVehiclePhysicsSingle(state, input, environment, subDt);
    }
    return lastOut;
  }
  return _stepVehiclePhysicsSingle(state, input, environment, dtSec);
}

function _stepVehiclePhysicsSingle(state, input, environment, dtSec = PHYSICS_DT) {
  const car = state.car;
  const engine = state.engine;
  const mass = state.massKg;

  if (state.collisionCooldown > 0) state.collisionCooldown = Math.max(0, state.collisionCooldown - dtSec);
  if (state.resetFlashTimer > 0) state.resetFlashTimer = Math.max(0, state.resetFlashTimer - dtSec);
  state.lastImpactImpulse *= Math.max(0, 1 - dtSec * 12);

  // Sanitize inputs (+ optional player assists passed via environment.assists)
  const assists = environment.assists || null;
  let throttleIn = Math.max(0, Math.min(1, input.throttle || 0));
  let brakeIn = Math.max(0, Math.min(1, input.brake || 0));
  let steerIn = Math.max(-1, Math.min(1, input.steer || 0)); // -1 left, +1 right
  const handbrakeIn = Math.max(0, Math.min(1, input.handbrake || 0));

  if (assists) {
    if (assists.autoGas && brakeIn < 0.05 && handbrakeIn < 0.05) {
      throttleIn = Math.max(throttleIn, 0.94);
    }
    if (assists.brakeAssist && assists.suggestedBrake > 0 && brakeIn < assists.suggestedBrake) {
      brakeIn = assists.suggestedBrake;
      throttleIn *= 0.25;
    }
    if (assists.steerAssist && assists.steerNudge) {
      steerIn = Math.max(-1, Math.min(1, steerIn + assists.steerNudge));
    }
  }

  const wantNitro = (input.nitro || 0) > 0.5 && state.nitro > 1.5 && throttleIn > 0.25 && state.engineState.gear >= 1;

  state.throttleInput = throttleIn;
  state.brakeInput = brakeIn;
  state.handbrakeInput = handbrakeIn;
  state.nitroActive = wantNitro;
  if (wantNitro) {
    state.nitro = Math.max(0, state.nitro - 22 * dtSec);
  } else {
    // Rewarding drift-to-nitro fill scaled by angle and speed
    const absDrift = Math.abs(state.driftAngleDeg);
    const driftBonus = (absDrift > 8 && state.speedMs > 9)
      ? Math.min(14, (absDrift - 6) * 0.48 * Math.min(1.4, state.speedMs / 22))
      : 0;
    const brakeRegen = brakeIn > 0.3 && state.speedMs > 8 ? 1.8 : 0;
    state.nitro = Math.min(car.nitroCapacity, state.nitro + (1.2 + driftBonus + brakeRegen) * dtSec);
  }

  // Forward (-Z at yaw=0) and Right (+X at yaw=0) unit vectors
  const sinY = Math.sin(state.yaw);
  const cosY = Math.cos(state.yaw);
  const fwdX = -sinY;
  const fwdZ = -cosY;
  const rightX = cosY;
  const rightZ = -sinY;

  // Decompose world velocity into car local frame
  const vFwd = state.vx * fwdX + state.vz * fwdZ;
  const vLat = state.vx * rightX + state.vz * rightZ;
  state.forwardSpeedMs = vFwd;
  state.lateralSpeedMs = vLat;
  state.speedMs = Math.hypot(vFwd, vLat);
  state.isBraking = brakeIn > 0.08 && vFwd > 0.6;
  state.isReversing = state.engineState.gear === -1;

  // Speed-sensitive steering angle (high speed limits lock for stability)
  const maxSteerRad = (car.maxSteerDeg * Math.PI) / 180;
  const speedFactor = 1 / (1 + (state.speedMs / 38) * (state.speedMs / 38) * 1.35);
  const targetSteer = steerIn * maxSteerRad * Math.max(0.28, speedFactor);
  const steerRate = Math.abs(targetSteer) > Math.abs(state.steerAngle) ? 6.2 : 8.6;
  state.steerAngle += (targetSteer - state.steerAngle) * (1 - Math.exp(-steerRate * dtSec));

  // Aerodynamic drag & downforce
  const vSq = vFwd * vFwd;
  const dragMag = 0.5 * AIR_DENSITY * car.dragCoeff * car.frontalArea * vSq;
  const dragForce = vFwd >= 0 ? -dragMag : dragMag;
  const downforceFront = 0.5 * AIR_DENSITY * car.downforceFront * car.frontalArea * vSq;
  const downforceRear = 0.5 * AIR_DENSITY * car.downforceRear * car.frontalArea * vSq;

  // Dynamic weight transfer (using last step accelerations)
  const staticFrontN = mass * GRAVITY * state.weightDistFront;
  const staticRearN = mass * GRAVITY * (1 - state.weightDistFront);
  const longTransferN = (mass * state.accelLongG * GRAVITY * car.cgHeight) / car.wheelbase;
  const latTransferN = (mass * state.accelLatG * GRAVITY * car.cgHeight) / car.width;

  const frontAxleN = Math.max(900, staticFrontN - longTransferN + downforceFront);
  const rearAxleN = Math.max(900, staticRearN + longTransferN + downforceRear);

  // Per-wheel vertical loads [FL, FR, RL, RR]
  const wLoad = [
    Math.max(300, frontAxleN * 0.5 + latTransferN * 0.5),
    Math.max(300, frontAxleN * 0.5 - latTransferN * 0.5),
    Math.max(300, rearAxleN * 0.5 + latTransferN * 0.5),
    Math.max(300, rearAxleN * 0.5 - latTransferN * 0.5)
  ];

  // Surface + weather grip multiplier
  const rainMul = environment.weatherGripMul || 1.0;
  const trackGrip = environment.surfaceGrip || 1.0;
  const isDirt = environment.surfaceType === 'dirt' || environment.surfaceType === 'grass';
  const rallyBonus = isDirt && car.dirtGripBonus ? car.dirtGripBonus : 1.0;
  const damageGripLoss = 1 - (state.damage / 100) * 0.14;
  const baseMu = Math.max(0.32, car.tireGripMul * trackGrip * rainMul * rallyBonus * damageGripLoss);

  // Wheel angular speed of driven axle
  const rWheel = car.wheelRadius;
  const nominalWheelOmega = vFwd / rWheel;
  const drivenOmega =
    car.drivetrain === 'FWD'
      ? (state.wheels[0].omega + state.wheels[1].omega) * 0.5
      : car.drivetrain === 'RWD'
        ? (state.wheels[2].omega + state.wheels[3].omega) * 0.5
        : (state.wheels[0].omega + state.wheels[1].omega + state.wheels[2].omega + state.wheels[3].omega) * 0.25;

  // Step powertrain
  const effectiveThrottle = (state.engineState.gear === -1 && brakeIn > 0.05) ? brakeIn : throttleIn;
  const effectiveBrake = (state.engineState.gear === -1 && throttleIn > 0.05) ? throttleIn : brakeIn;

  const powerOut = stepEngine(state.engineState, car, engine, {
    throttle: effectiveThrottle,
    brake: effectiveBrake,
    drivenWheelSpeedRadPerSec: Math.abs(drivenOmega) > Math.abs(nominalWheelOmega) * 0.6 ? drivenOmega : nominalWheelOmega,
    transmissionMode: state.transmissionMode,
    forwardSpeedMs: vFwd,
    nitroActive: wantNitro,
    dtSec
  });

  // Drivetrain torque distribution (FWD / RWD / AWD)
  const totalDriveForce = powerOut.wheelTorqueTotalNm / rWheel;
  let frontDriveForce = 0;
  let rearDriveForce = 0;
  if (car.drivetrain === 'FWD') {
    frontDriveForce = totalDriveForce;
  } else if (car.drivetrain === 'RWD') {
    rearDriveForce = totalDriveForce;
  } else {
    const splitF = car.awdSplitFront ?? 0.40;
    frontDriveForce = totalDriveForce * splitF;
    rearDriveForce = totalDriveForce * (1 - splitF);
  }

  // Braking forces (front bias 65/35 + handbrake locking rear wheels!)
  const brakeActive = (state.engineState.gear === -1 ? (throttleIn > 0.05 && vFwd < -0.5) : (brakeIn > 0.05 && vFwd > 0.4));
  const brakeMag = brakeActive ? car.brakeForceMax * effectiveBrake : 0;
  const frontBrakeForce = brakeMag * 0.65;
  const rearBrakeForce = brakeMag * 0.35 + (handbrakeIn > 0.1 ? car.brakeForceMax * 0.58 * handbrakeIn : 0);

  // Compute tire longitudinal & lateral forces at each axle
  const frontAxleZ = car.wheelbase * (1 - state.weightDistFront);
  const rearAxleZ = -car.wheelbase * state.weightDistFront;

  // Axle lateral velocities including yaw rate (+yaw turns -Z toward -X, so front axle moves toward -right)
  const vLatFront = vLat - state.angularVelY * frontAxleZ;
  const vLatRear = vLat - state.angularVelY * rearAxleZ;
  const speedSafe = Math.max(2.0, Math.hypot(vFwd, vLat));

  // Tire slip angles (front steered by steerAngle!)
  const alphaFront = state.steerAngle - Math.atan2(vLatFront, Math.abs(vFwd) + 2.0);
  const alphaRear = -Math.atan2(vLatRear, Math.abs(vFwd) + 2.0);

  // Peak grip capacity per axle
  const frontMaxN = frontAxleN * baseMu;
  const rearMaxN = rearAxleN * baseMu * (handbrakeIn > 0.2 ? 0.58 : 1.0); // handbrake breaks rear traction!

  // Net longitudinal force requested at each axle
  const dirSign = vFwd >= 0 ? 1 : -1;
  let fLongFrontReq = frontDriveForce - (brakeActive ? frontBrakeForce * dirSign : 0);
  let fLongRearReq = rearDriveForce - (brakeActive ? rearBrakeForce * dirSign : 0);

  // Rolling resistance
  const rollRes = (isDirt ? 0.036 : 0.014) * mass * GRAVITY * Math.tanh(vFwd * 0.8);

  // Longitudinal clamp + slip ratio estimation
  const fLongFront = Math.max(-frontMaxN, Math.min(frontMaxN, fLongFrontReq));
  const fLongRear = Math.max(-rearMaxN, Math.min(rearMaxN, fLongRearReq));
  const frontLongExcess = Math.max(0, Math.abs(fLongFrontReq) - frontMaxN) / Math.max(1, frontMaxN);
  const rearLongExcess = Math.max(0, Math.abs(fLongRearReq) - rearMaxN) / Math.max(1, rearMaxN);

  // Combined-slip traction circle: heavy wheelspin/braking steals lateral grip (authentic FWD understeer / RWD oversteer!)
  const frontLatCap = Math.sqrt(Math.max(0.08, 1 - Math.pow(Math.min(0.95, Math.abs(fLongFront) / Math.max(1, frontMaxN)), 2))) * frontMaxN;
  const rearLatCap = Math.sqrt(Math.max(0.06, 1 - Math.pow(Math.min(0.95, Math.abs(fLongRear) / Math.max(1, rearMaxN)), 2))) * rearMaxN;

  // Pacejka lateral forces
  const stiffF = car.drivetrain === 'FWD' ? 9.6 : 10.6;
  const stiffR = car.drivetrain === 'RWD' ? 8.9 : 10.4;
  const fLatFront = tireMagicFormula(alphaFront, stiffF, 1.38) * frontLatCap * Math.min(1, speedSafe / 2.2);
  const fLatRear = tireMagicFormula(alphaRear, stiffR, 1.35) * rearLatCap * Math.min(1, speedSafe / 2.2);

  // Rotate front tire forces by steerAngle into car local frame
  const cosS = Math.cos(state.steerAngle);
  const sinS = Math.sin(state.steerAngle);
  const fTotalLong = fLongFront * cosS - fLatFront * sinS + fLongRear + dragForce - rollRes;
  const fTotalLat = fLongFront * sinS + fLatFront * cosS + fLatRear;

  // Yaw moment (positive turns left in right-handed Y-up: +Y is CCW, note steerIn +1 = right => negative yaw!)
  // Flip steer sign convention cleanly: steerIn -1 = left (+yaw), steerIn +1 = right (-yaw)
  const yawInertia = mass * (car.length * car.length + car.width * car.width) * 0.095;
  const frontLatLocal = fLongFront * sinS + fLatFront * cosS;
  const yawTorque = -(frontLatLocal * frontAxleZ + fLatRear * rearAxleZ);

  // Low-speed kinematic turn blend so cars feel planted and controllable at parking speeds
  let nextYawVel = state.angularVelY + (yawTorque / yawInertia) * dtSec;
  // Subtle aerodynamic yaw damping
  nextYawVel *= Math.exp(-(1.2 + Math.min(2.2, state.speedMs * 0.035)) * dtSec);
  if (Math.abs(vFwd) < 1.2 && Math.abs(throttleIn) < 0.05 && Math.abs(brakeIn) < 0.05) {
    nextYawVel *= Math.exp(-8 * dtSec);
  }
  state.angularVelY = Math.max(-4.5, Math.min(4.5, nextYawVel));

  // Wait — double check steering sign!
  // At yaw = 0, fwd = (0, 0, -1), right = (1, 0, 0).
  // Steer RIGHT (+steerIn > 0): yaw should DECREASE (turn clockwise when viewed from top).
  // alphaFront = +steerAngle - atan2(vLatFront, |vFwd|). So +steerAngle => +fLatFront => yawTorque = -fLatFront*frontAxleZ < 0 => yaw DECREASES!
  // And +fTotalLat pushes car toward +rightX (right side). Consistent!
  state.yaw += state.angularVelY * dtSec;

  // Local accelerations
  const aLong = fTotalLong / mass;
  const aLat = fTotalLat / mass;
  state.accelLongG += ((aLong / GRAVITY) - state.accelLongG) * (1 - Math.exp(-12 * dtSec));
  state.accelLatG += ((aLat / GRAVITY) - state.accelLatG) * (1 - Math.exp(-12 * dtSec));

  // Convert local acceleration back to world XZ
  const worldAx = aLong * fwdX + aLat * rightX;
  const worldAz = aLong * fwdZ + aLat * rightZ;
  state.vx += worldAx * dtSec;
  state.vz += worldAz * dtSec;

  // Clean zero-stop clamp when practically stopped with no throttle
  if (state.speedMs < 0.18 && throttleIn < 0.02 && (brakeIn > 0.05 || handbrakeIn > 0.1)) {
    state.vx = 0;
    state.vz = 0;
    state.angularVelY = 0;
  }

  // Gravity slope component on elevation changes
  const slopeAccel = -GRAVITY * Math.sin(state.terrainPitch) * 0.45;
  state.vx += slopeAccel * fwdX * dtSec;
  state.vz += slopeAccel * fwdZ * dtSec;

  // Clamp absolute velocity safety guard (125 m/s = 450 km/h)
  const sp = Math.hypot(state.vx, state.vz);
  if (sp > 125) {
    state.vx *= 125 / sp;
    state.vz *= 125 / sp;
  }

  // Integrate position
  state.x += state.vx * dtSec;
  state.z += state.vz * dtSec;

  // Body pitch/roll spring-damper attitude (squat/dive/roll)
  const targetPitch = -Math.max(-0.07, Math.min(0.07, state.accelLongG * 0.032)) + state.terrainPitch;
  const targetRoll = Math.max(-0.085, Math.min(0.085, state.accelLatG * 0.042));
  const pitchStiff = 46, pitchDamp = 9.5;
  const rollStiff = 42, rollDamp = 8.8;
  state.pitchVel += ((targetPitch - state.pitch) * pitchStiff - state.pitchVel * pitchDamp) * dtSec;
  state.rollVel += ((targetRoll - state.roll) * rollStiff - state.rollVel * rollDamp) * dtSec;
  state.pitch += state.pitchVel * dtSec;
  state.roll += state.rollVel * dtSec;

  // Per-wheel kinematics & suspension compression
  const roadBump = isDirt ? Math.sin(state.x * 1.9 + state.z * 2.1) * 0.018 * Math.min(1, state.speedMs / 10) : 0;
  let maxSkid = 0;
  for (let i = 0; i < 4; i++) {
    const w = state.wheels[i];
    const isFront = i < 2;
    const isDriven = car.drivetrain === 'AWD' || (car.drivetrain === 'FWD' && isFront) || (car.drivetrain === 'RWD' && !isFront);
    const excess = isFront ? frontLongExcess : rearLongExcess;
    const slipAng = isFront ? alphaFront : alphaRear;
    const locked = (!isFront && handbrakeIn > 0.35) || (brakeActive && excess > 0.55);

    const targetOmega = locked
      ? 0
      : (vFwd / rWheel) + (isDriven && throttleIn > 0.1 ? excess * 18 * (state.engineState.gear === -1 ? -1 : 1) : 0);
    w.omega += (targetOmega - w.omega) * (1 - Math.exp(-22 * dtSec));
    w.spinRad += w.omega * dtSec;
    w.loadN = wLoad[i];
    w.slipRatio = excess;
    w.slipAngle = slipAng;

    const kSpring = isFront ? car.springKFront : car.springKRear;
    const compRaw = (wLoad[i] / kSpring) + (i % 2 === 0 ? roadBump : -roadBump * 0.7);
    w.suspComp = Math.max(0.01, Math.min(car.suspRestLen * 0.92, compRaw));

    const slideScore = Math.min(1, Math.abs(slipAng) * 3.1 + excess * 0.9 + (locked && state.speedMs > 4 ? 0.85 : 0));
    w.isSliding = slideScore > 0.42 && state.speedMs > 3.5;
    if (w.isSliding && slideScore > maxSkid) maxSkid = slideScore;
  }

  state.skidIntensity = state.skidIntensity + (maxSkid - state.skidIntensity) * (1 - Math.exp(-10 * dtSec));
  state.driftAngleDeg = state.speedMs > 2.5
    ? Math.atan2(vLat, Math.abs(vFwd) + 0.5) * (180 / Math.PI)
    : 0;

  return {
    shiftOccurred: powerOut.shiftOccurred,
    rpmNorm: powerOut.rpmNorm,
    nitroActive: wantNitro
  };
}

/**
 * Car-to-car elastic-damped impulse collision on XZ plane.
 * Returns impact magnitude in m/s if collision occurred.
 */
export function resolveCarCollision(a, b) {
  if (a.isGhost || b.isGhost) return 0;
  const dx = b.x - a.x;
  const dz = b.z - a.z;
  const dist = Math.hypot(dx, dz);
  const radA = Math.max(a.car.width, a.car.length * 0.62) * 0.62;
  const radB = Math.max(b.car.width, b.car.length * 0.62) * 0.62;
  const minDist = radA + radB;
  if (dist >= minDist || dist < 1e-4) return 0;

  const nx = dx / dist;
  const nz = dz / dist;
  const overlap = minDist - dist;
  const totalMass = a.massKg + b.massKg;
  const shareA = b.massKg / totalMass;
  const shareB = a.massKg / totalMass;

  // Positional separation
  a.x -= nx * overlap * shareA;
  a.z -= nz * overlap * shareA;
  b.x += nx * overlap * shareB;
  b.z += nz * overlap * shareB;

  // Relative velocity along normal
  const rvx = b.vx - a.vx;
  const rvz = b.vz - a.vz;
  const velAlongNormal = rvx * nx + rvz * nz;
  if (velAlongNormal > 0) return 0;

  const restitution = 0.28;
  const j = -(1 + restitution) * velAlongNormal / (1 / a.massKg + 1 / b.massKg);
  a.vx -= (j / a.massKg) * nx;
  a.vz -= (j / a.massKg) * nz;
  b.vx += (j / b.massKg) * nx;
  b.vz += (j / b.massKg) * nz;

  const impact = Math.abs(velAlongNormal);
  if (impact > 2.2) {
    a.damage = Math.min(100, a.damage + Math.min(14, impact * 0.65));
    b.damage = Math.min(100, b.damage + Math.min(14, impact * 0.65));
    a.lastImpactImpulse = Math.max(a.lastImpactImpulse, impact);
    b.lastImpactImpulse = Math.max(b.lastImpactImpulse, impact);
  }
  return impact;
}
