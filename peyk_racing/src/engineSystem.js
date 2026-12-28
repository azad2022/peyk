/**
 * PEYK RACING — Authentic Powertrain & Transmission Simulation
 * Handles torque curve interpolation, turbo/supercharger spool, EV direct torque,
 * automatic & manual gearboxes, shift delay torque cut, engine braking, and fuel/battery drain.
 */

export function sampleTorqueCurve(curve, rpmRatio) {
  const r = Math.max(0, Math.min(1, rpmRatio));
  for (let i = 0; i < curve.length - 1; i++) {
    const [r0, t0] = curve[i];
    const [r1, t1] = curve[i + 1];
    if (r >= r0 && r <= r1) {
      const f = (r - r0) / Math.max(1e-5, r1 - r0);
      return t0 + (t1 - t0) * f;
    }
  }
  return curve[curve.length - 1][1];
}

export function computePowerKwAtRpm(engine, rpm, boostBar = 0) {
  const ratio = Math.max(0, Math.min(1, rpm / engine.redlineRpm));
  const curveFrac = sampleTorqueCurve(engine.torqueCurve, ratio);
  let torque = engine.maxTorqueNm * curveFrac;
  if (engine.turbo && boostBar > 0) {
    const boostFrac = Math.min(1, boostBar / engine.turbo.maxBoostBar);
    torque = torque / (1 + engine.turbo.torqueBonus) * (1 + engine.turbo.torqueBonus * boostFrac);
  }
  // P(W) = T(Nm) * omega(rad/s)
  const kw = (torque * (rpm * 2 * Math.PI / 60)) / 1000;
  return { torqueNm: torque, powerKw: kw };
}

export function computeTotalMassKg(car, engine) {
  return car.chassisMassKg + engine.massKg;
}

export function computeEffectiveWeightDistFront(car, engine) {
  // Heavier engine shifts CG slightly toward the engine bay (front-bias for non-mid cars, rear-bias for mid/EV)
  const baseEngine = car.defaultEngine;
  const isMidEngine = car.silhouette === 'supercar' || car.silhouette === 'hypercar';
  const massShift = (engine.massKg - 160) * 0.00022;
  const signedShift = isMidEngine ? -massShift : massShift;
  return Math.max(0.36, Math.min(0.65, car.weightDistFront + signedShift));
}

export function computeEffectiveFinalDrive(car, engine) {
  if (engine.kind === 'ev') return 1.0;
  return car.finalDrive * (engine.finalDriveMul || 1.0);
}

export function computeEffectiveGearRatios(car, engine) {
  if (engine.kind === 'ev') return [9.2]; // direct single-speed reduction
  return car.gearRatios;
}

export function createEngineState(engine) {
  return {
    rpm: engine.idleRpm,
    throttleFiltered: 0,
    boostBar: 0,
    gear: 1, // -1 reverse, 0 neutral, 1..N forward
    shiftTimer: 0,
    pendingGear: 0,
    fuelFrac: 1.0, // fuel for ICE or battery SoC for EV
    lastShiftPop: 0,
    limiterHit: false,
    outputTorqueNm: 0,
    outputPowerKw: 0
  };
}

export function requestGearShift(state, car, engine, targetGear) {
  const ratios = computeEffectiveGearRatios(car, engine);
  const maxGear = ratios.length;
  const clamped = Math.max(-1, Math.min(maxGear, targetGear));
  if (engine.kind === 'ev') {
    // EV switches between Reverse (-1) and Drive (1) instantaneously
    const evGear = clamped < 0 ? -1 : 1;
    state.gear = evGear;
    return false;
  }
  if (clamped === state.gear || state.shiftTimer > 0) return false;
  if (clamped === 0) {
    state.gear = 0;
    return true;
  }
  state.pendingGear = clamped;
  state.shiftTimer = engine.shiftDelaySec;
  state.lastShiftPop = clamped > state.gear ? 1.0 : 0.6;
  return true;
}

/**
 * Step powertrain by dtSec.
 * Returns { wheelTorqueTotalNm, shiftOccurred, rpmNorm }
 */
export function stepEngine(state, car, engine, {
  throttle,
  brake,
  drivenWheelSpeedRadPerSec,
  transmissionMode, // 'auto' | 'manual'
  forwardSpeedMs,
  nitroActive,
  dtSec
}) {
  const ratios = computeEffectiveGearRatios(car, engine);
  const finalDrive = computeEffectiveFinalDrive(car, engine);
  let shiftOccurred = false;

  // Throttle actuator response lag
  const thrTarget = Math.max(0, Math.min(1, throttle));
  const thrAlpha = 1 - Math.exp(-engine.throttleResponse * dtSec);
  state.throttleFiltered += (thrTarget - state.throttleFiltered) * thrAlpha;

  // Shift pop decay
  state.lastShiftPop = Math.max(0, state.lastShiftPop - dtSec * 4.5);

  // Active shift timer (torque cut while clutch engages)
  let inShiftCut = false;
  if (state.shiftTimer > 0) {
    state.shiftTimer -= dtSec;
    inShiftCut = true;
    if (state.shiftTimer <= 0) {
      state.shiftTimer = 0;
      if (state.pendingGear !== 0) {
        state.gear = state.pendingGear;
        state.pendingGear = 0;
        shiftOccurred = true;
      }
    }
  }

  // Automatic transmission shifting (never forces gears on EV beyond R/D)
  if (engine.kind === 'ev') {
    if (brake > 0.25 && forwardSpeedMs < 0.8 && throttle < 0.1) {
      state.gear = -1;
    } else if (throttle > 0.15 && forwardSpeedMs > -0.8) {
      state.gear = 1;
    } else if (state.gear === 0) {
      state.gear = 1;
    }
  } else if (transmissionMode === 'auto' && state.shiftTimer <= 0) {
    if (state.gear === -1 && throttle > 0.12 && forwardSpeedMs > -0.8) {
      state.gear = 1;
    } else if (state.gear >= 1 && brake > 0.35 && forwardSpeedMs < 0.6 && throttle < 0.1) {
      state.gear = -1;
    } else if (state.gear >= 1) {
      const upshiftRatio = 0.84 + Math.min(0.11, state.throttleFiltered * 0.10);
      const downshiftRatio = 0.42;
      if (state.rpm > engine.redlineRpm * upshiftRatio && state.gear < ratios.length && forwardSpeedMs > 3.5) {
        requestGearShift(state, car, engine, state.gear + 1);
      } else if (state.rpm < engine.redlineRpm * downshiftRatio && state.gear > 1) {
        requestGearShift(state, car, engine, state.gear - 1);
      }
    }
  }

  // Determine active gear ratio
  let gearRatio = 0;
  if (state.gear === -1) {
    gearRatio = engine.kind === 'ev' ? -9.2 : car.reverseRatio;
  } else if (state.gear >= 1 && state.gear <= ratios.length) {
    gearRatio = ratios[state.gear - 1];
  }

  const totalRatio = gearRatio * finalDrive;

  // Compute wheel-coupled RPM vs idle/clutch-slip RPM
  const wheelCoupledRpm = Math.abs(drivenWheelSpeedRadPerSec * totalRatio) * 60 / (2 * Math.PI);
  const targetRpm = engine.kind === 'ev'
    ? wheelCoupledRpm
    : Math.max(engine.idleRpm + state.throttleFiltered * 1100, wheelCoupledRpm);

  const rpmSmooth = engine.kind === 'ev' ? 28 : (inShiftCut ? 7.5 : 14);
  state.rpm += (Math.min(engine.maxRpm, targetRpm) - state.rpm) * (1 - Math.exp(-rpmSmooth * dtSec));
  if (engine.kind !== 'ev' && state.rpm < engine.idleRpm) state.rpm = engine.idleRpm;

  const rpmRatio = Math.max(0, Math.min(1, state.rpm / engine.redlineRpm));

  // Rev limiter cut (ICE only)
  state.limiterHit = engine.kind !== 'ev' && state.rpm >= engine.redlineRpm * 0.992;

  // Turbo/Supercharger spool dynamics
  if (engine.turbo) {
    const t = engine.turbo;
    const spoolEnable = rpmRatio > t.spoolMinRpmRatio ? Math.min(1, (rpmRatio - t.spoolMinRpmRatio) / 0.35) : 0;
    const targetBoost = state.throttleFiltered * t.maxBoostBar * spoolEnable;
    const rate = targetBoost > state.boostBar ? t.spoolRate : t.bleedRate;
    state.boostBar += (targetBoost - state.boostBar) * (1 - Math.exp(-rate * dtSec));
  } else {
    state.boostBar = 0;
  }

  // Sample torque curve at current RPM
  const baseFrac = sampleTorqueCurve(engine.torqueCurve, rpmRatio);
  let rawTorque = engine.maxTorqueNm * baseFrac;

  if (engine.turbo) {
    const boostFrac = Math.min(1, state.boostBar / engine.turbo.maxBoostBar);
    const unboosted = rawTorque / (1 + engine.turbo.torqueBonus);
    rawTorque = unboosted * (1 + engine.turbo.torqueBonus * boostFrac);
  }

  // Apply throttle, shift-cut, limiter, and fuel/battery depletion (soft limp if empty)
  let engineTorqueNm = 0;
  if (state.gear === 0 || inShiftCut) {
    engineTorqueNm = 0;
  } else if (state.throttleFiltered > 0.03 && !state.limiterHit) {
    const energyMul = state.fuelFrac > 0.005 ? 1.0 : 0.42; // limp mode if depleted
    engineTorqueNm = rawTorque * state.throttleFiltered * energyMul;
    if (nitroActive) {
      engineTorqueNm *= 1.46; // genuine boost torque
    }
  } else if (state.throttleFiltered <= 0.03 && state.rpm > engine.idleRpm * 1.15) {
    // Engine braking / EV regenerative braking
    engineTorqueNm = -engine.engineBrakeTorque * Math.min(1, rpmRatio * 1.35);
    if (engine.kind === 'ev' && forwardSpeedMs > 2) {
      state.fuelFrac = Math.min(1, state.fuelFrac + 0.00018 * dtSec * Math.min(4, forwardSpeedMs / 10));
    }
  }

  // Fuel / battery consumption proportional to power output
  const outputPowerKw = Math.max(0, (Math.abs(engineTorqueNm) * state.rpm * 2 * Math.PI / 60) / 1000);
  state.outputTorqueNm = Math.max(0, engineTorqueNm);
  state.outputPowerKw = outputPowerKw;
  if (outputPowerKw > 1) {
    const drain = (outputPowerKw * engine.fuelBurnPerKwHr / 3600) * dtSec / Math.max(20, car.tankCapacity);
    state.fuelFrac = Math.max(0, state.fuelFrac - drain * 1.4);
  }

  // Drivetrain mechanical efficiency
  const eff = engine.kind === 'ev' ? 0.94 : 0.86;
  const wheelTorqueTotalNm = engineTorqueNm * totalRatio * eff;

  return {
    wheelTorqueTotalNm,
    shiftOccurred,
    rpmNorm: rpmRatio,
    inShiftCut
  };
}
