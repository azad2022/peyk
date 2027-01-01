/**
 * PEYK RACING — Core Race Simulation Manager
 *
 * Manages:
 *  - Decoupled 60 Hz fixed-timestep vehicle physics accumulator (frameDt clamped to 0.05s)
 *  - Modes: quick (vs AI), career (3-star events), time_trial (with ghost),
 *    traffic (civilian traffic + near-miss combo), free_drive, multiplayer (Host-Authoritative)
 *  - Countdown, lap timing, sector split deltas, fair auto-reset + manual reset
 *  - Animated water, skid-mark ring buffer, dust/smoke/exhaust/sparks/rain
 *  - Smooth per-frame remote multiplayer interpolation (dead-reckoning + exponential blend)
 *  - Clean GPU resource disposal between races
 */

import * as THREE from '../libs/three.module.js';
import {
  CARS,
  getCarById,
  getDifficultyById,
  getEngineById,
  getPaintByHexOrId,
  getRimById,
  getTrackById,
  getWeatherById
} from './data.js';
import { buildTrackData, resetVehicleToTrack, updateVehicleOnTrack } from './trackSystem.js';
import {
  PHYSICS_DT,
  applyGearShiftInput,
  createVehicleState,
  resolveCarCollision,
  stepVehiclePhysics
} from './vehiclePhysics.js';
import { createAiBrain, computeAiInput } from './aiDrivers.js';
import { createVehicleMesh, disposeObject3D, updateVehicleVisual } from './vehicleMesh.js';
import { buildSkyDome, buildTrackEnvironment, createParticleSystem } from './environmentBuilder.js';
import { createTrafficSystem } from './trafficSystem.js';
import { createGhostCarMesh, createTrafficCarMesh } from './worldAssets.js';

export class RaceSession {
  constructor(gameRenderer, cameraCtrl, audio, input, multiplayer) {
    this.gameRenderer = gameRenderer;
    this.cameraCtrl = cameraCtrl;
    this.audio = audio;
    this.input = input;
    this.multiplayer = multiplayer;

    this.scene = null;
    this.envRT = null;
    this.sunLight = null;
    this.skyMesh = null;
    this.gantryLights = [];
    this.waterUpdater = null;
    this.track = null;
    this.weather = null;
    this.particles = null;
    this.mode = 'quick';
    this.careerEvent = null;
    this.totalLaps = 2;
    this.difficulty = getDifficultyById('medium');
    this.assists = { autoGas: false, brakeAssist: false, steerAssist: false };
    this.phase = 'idle'; // countdown | racing | paused | finished
    this.countdown = 3.2;
    this.lastBeepInt = 4;
    this.raceTimeMs = 0;
    this.accumulator = 0;
    this.simTimeSec = 0;

    // Traffic mode
    this.trafficSys = null;
    this.trafficMeshes = [];

    // Time trial ghost playback & recording
    this.ghostPlayback = null;
    this.ghostMesh = null;
    this.ghostRecFrames = [];
    this.bestGhostFrames = null;
    this.bestGhostLapMs = 0;
    this._lastGhostRecMs = 0;

    // Multiplayer smooth interpolation targets per vehicle id
    this._remoteTargets = new Map();

    this.vehicles = [];
    this.playerVehicle = null;
    this.onHudUpdate = null;
    this.onRaceFinish = null;
    this.onPhaseChange = null;
    this.onSectorSplit = null;
    this.onAutoReset = null;

    this._lastHudAt = 0;
    this._lastDustAt = 0;
    this._lastExhaustAt = 0;
    this._lastSkidAt = 0;
    this._goLightTimer = 0;
    this._manualLights = null;
    this._fpsSmoothed = 60;
    this._fpsEvalTimer = 0;
    this._allStatesScratch = [];
    this._hudPositionsScratch = [];
    this._exhaustPosScratch = [];
    this._wheelPosScratch = [];
    this._assistScratch = { autoGas: false, brakeAssist: false, steerAssist: false, suggestedBrake: 0, steerNudge: 0 };
  }

  start(config) {
    this.dispose();

    const {
      mode = 'quick',
      trackId = 'mountain',
      weatherId = 'sunny',
      laps = 2,
      difficulty = 'medium',
      quality = 'medium',
      transmissionMode = 'auto',
      worldSeed = 202607,
      careerEvent = null,
      assists = null,
      ghostData = null,
      localPlayer = { id: 'player', name: 'شما', carId: 'rally_awd', engineId: 'i4_turbo', paintId: 'amber', rimId: 'rally_dish' },
      mpPlayers = null
    } = config;

    this.mode = mode;
    this.careerEvent = careerEvent;
    this.totalLaps = (mode === 'free_drive' || mode === 'traffic') ? 0 : laps;
    this.difficulty = getDifficultyById(difficulty);
    this.assists = {
      autoGas: !!assists?.autoGas,
      brakeAssist: !!assists?.brakeAssist,
      steerAssist: !!assists?.steerAssist
    };
    this.weather = getWeatherById(weatherId);
    const trackDef = getTrackById(trackId);
    this.track = buildTrackData(trackDef, 280);

    // Build Three.js scene & lighting
    this.scene = new THREE.Scene();
    const lightRefs = this.gameRenderer.applyWeatherLighting(this.scene, this.weather, quality);
    this.sunLight = lightRefs.sun;
    this.envRT = lightRefs.envRT;

    const sky = buildSkyDome(this.weather);
    this.skyMesh = sky;
    this.scene.add(sky);

    const envGroup = buildTrackEnvironment(this.track, this.weather, quality, worldSeed);
    this.gantryLights = (envGroup.userData && envGroup.userData.gantryLights) || [];
    this.waterUpdater = (envGroup.userData && envGroup.userData.updateWater) || null;
    this._goLightTimer = 0;
    this.scene.add(envGroup);

    this.particles = createParticleSystem(this.weather, this.track, quality);
    this.scene.add(this.particles.group);

    // Assemble racer roster
    const roster = [];
    if (mode === 'multiplayer' && Array.isArray(mpPlayers) && mpPlayers.length >= 2) {
      mpPlayers.slice(0, 4).forEach((p) => {
        roster.push({
          id: p.id,
          name: p.name || 'بازیکن',
          carId: p.carId || 'rally_awd',
          engineId: p.engineId || 'i4_turbo',
          paintId: p.paintId || 'amber',
          rimId: p.rimId || 'rally_dish',
          isLocal: p.id === this.multiplayer.localPlayerId
        });
      });
    } else {
      roster.push({
        id: localPlayer.id || 'player',
        name: localPlayer.name || 'شما',
        carId: localPlayer.carId,
        engineId: localPlayer.engineId,
        paintId: localPlayer.paintId,
        rimId: localPlayer.rimId,
        isLocal: true
      });
      if (mode === 'quick' || mode === 'career') {
        const playerCar = getCarById(localPlayer.carId);
        const aiNames = ['آرش', 'سارا', 'کیان'];
        const aiPaints = ['cobalt', 'crimson', 'emerald'];
        const sorted = [...CARS]
          .filter((c) => c.id !== playerCar.id)
          .sort((a, b) => Math.abs(a.aiPreference - playerCar.aiPreference) - Math.abs(b.aiPreference - playerCar.aiPreference));
        for (let i = 0; i < 3; i++) {
          const ac = sorted[i % sorted.length];
          roster.push({
            id: `ai_${i}`,
            name: aiNames[i],
            carId: ac.id,
            engineId: ac.defaultEngine,
            paintId: aiPaints[i],
            rimId: ac.defaultRim,
            isLocal: false,
            isAi: true
          });
        }
      }
    }

    // Spawn vehicles on staggered starting grid (median-aware)
    this._manualLights = this.weather.lightsOnAuto;
    this.vehicles = roster.map((entry, idx) => {
      const car = getCarById(entry.carId);
      const engine = getEngineById(entry.engineId);
      const paint = getPaintByHexOrId(entry.paintId || car.defaultColor);
      const rim = getRimById(entry.rimId || car.defaultRim);
      const pose = this.track.getStartGridPose(idx, roster.length);

      const state = createVehicleState(car, engine, pose, pose.yaw, entry.id);
      state.splineT = pose.t;
      state.lightsOn = this.weather.lightsOnAuto;
      state.transmissionMode = entry.isLocal ? transmissionMode : 'auto';
      state.lap = 1;
      state.maxCheckpoint = 0;

      const mesh = createVehicleMesh(car, paint, rim, { withHeadlightBeams: entry.isLocal, quality });
      this.scene.add(mesh.root);
      updateVehicleVisual(mesh, state, 0);

      const aiBrain = entry.isAi ? createAiBrain(this.difficulty, idx) : null;
      const obj = {
        id: entry.id,
        name: entry.name,
        isLocal: !!entry.isLocal,
        isAi: !!entry.isAi,
        state,
        mesh,
        aiBrain,
        fallbackAiBrain: createAiBrain(getDifficultyById('medium'), idx),
        hudColor: mesh.paintMat.color.getStyle()
      };
      if (entry.isLocal) this.playerVehicle = obj;
      return obj;
    });

    if (!this.playerVehicle && this.vehicles.length > 0) {
      this.playerVehicle = this.vehicles[0];
    }

    // Traffic mode setup (deterministic civilian cars respecting boulevard median)
    if (mode === 'traffic') {
      const tfCount = quality === 'low' ? 10 : (quality === 'high' ? 18 : 14);
      this.trafficSys = createTrafficSystem(this.track, tfCount, worldSeed + 77);
      this.trafficMeshes = this.trafficSys.cars.map((tc) => {
        const m = createTrafficCarMesh(tc);
        m.position.set(tc.x, tc.y, tc.z);
        m.rotation.set(tc.pitch, tc.yaw, 0, 'YXZ');
        this.scene.add(m);
        return m;
      });
    }

    // Time Trial Ghost setup
    if (mode === 'time_trial') {
      this.ghostRecFrames = [];
      this.bestGhostFrames = null;
      this.bestGhostLapMs = 0;
      this._lastGhostRecMs = -999;
      if (ghostData && Array.isArray(ghostData.frames) && ghostData.frames.length >= 10) {
        this.ghostPlayback = ghostData;
        const gCar = getCarById(ghostData.carId || localPlayer.carId);
        this.ghostMesh = createGhostCarMesh(gCar);
        this.scene.add(this.ghostMesh);
      }
    }

    this.phase = (mode === 'free_drive' || mode === 'traffic') ? 'racing' : 'countdown';
    this.countdown = (mode === 'free_drive' || mode === 'traffic') ? 0 : 3.2;
    this.lastBeepInt = 4;
    this.raceTimeMs = 0;
    this.accumulator = 0;
    this.simTimeSec = 0;
    this.input.reset();
    this.cameraCtrl.reset();
    this.onPhaseChange?.(this.phase);
    this.audio.unlock();
  }

  toggleLights() {
    if (!this.playerVehicle) return;
    this._manualLights = !this.playerVehicle.state.lightsOn;
    this.playerVehicle.state.lightsOn = this._manualLights;
  }

  resetPlayerToTrack() {
    if (!this.playerVehicle || !this.track) return;
    if (this.multiplayer.isMultiplayerActive() && !this.multiplayer.isHost) return;
    resetVehicleToTrack(this.track, this.playerVehicle.state);
    this.cameraCtrl.reset();
    this.audio.playUiClick?.();
  }

  pause() {
    if (this.phase === 'racing' || this.phase === 'countdown') {
      this._prevPhase = this.phase;
      this.phase = 'paused';
      this.audio.silence();
      this.onPhaseChange?.('paused');
    }
  }

  resume() {
    if (this.phase === 'paused') {
      this.phase = this._prevPhase || 'racing';
      this.onPhaseChange?.(this.phase);
    }
  }

  finishTrafficSession() {
    if (this.mode !== 'traffic' || this._reportedFinish) return;
    this._reportedFinish = true;
    this.phase = 'finished';
    this.onPhaseChange?.('finished');
    this.audio.playLapChime(true);
    this.onRaceFinish?.(this.buildStandings());
  }

  applyRemoteSnapshot(packet, isPatch) {
    if (!this.multiplayer.isMultiplayerActive() || this.multiplayer.isHost) return;
    if (packet.ph) {
      if (packet.ph !== this.phase && packet.ph !== 'paused') {
        this.phase = packet.ph;
        this.onPhaseChange?.(this.phase);
      }
    }
    if (typeof packet.ct === 'number') this.raceTimeMs = packet.ct;
    if (typeof packet.cd === 'number') this.countdown = packet.cd;

    const cars = packet.cars || [];
    for (let i = 0; i < cars.length; i++) {
      const s = cars[i];
      const vObj = this.vehicles.find((v) => v.id === s.id);
      if (!vObj) continue;
      const st = vObj.state;
      // Store target for smooth per-frame dead-reckoning interpolation
      this._remoteTargets.set(s.id, {
        x: s.x, y: s.y, z: s.z,
        vx: s.vx, vz: s.vz,
        yaw: s.yw,
        atMs: performance.now(),
        isFull: !isPatch
      });
      // Snap only if wildly desynced (> 25m)
      if (Math.hypot(s.x - st.x, s.z - st.z) > 25) {
        st.x = s.x; st.y = s.y; st.z = s.z; st.yaw = s.yw;
      }
      st.vx = s.vx;
      st.vz = s.vz;
      st.angularVelY = s.av;
      st.pitch = s.p;
      st.roll = s.rl;
      st.steerAngle = s.st;
      st.speedMs = s.sp;
      st.engineState.rpm = s.rm;
      st.engineState.gear = s.gr;
      st.nitro = s.nt;
      st.nitroActive = !!s.na;
      st.isBraking = !!s.br;
      st.lightsOn = !!s.lt;
      st.damage = s.dm;
      st.skidIntensity = s.sk;
      st.driftAngleDeg = s.dr;
      st.lap = s.lp;
      st.totalProgress = s.pr;
      st.finished = !!s.fn;
      st.finishTimeMs = s.ft;
      st.bestLapMs = s.bl;
      st.isGhost = !!s.gh;
    }

    if (packet.ph === 'finished' && !this._reportedFinish) {
      this._reportedFinish = true;
      this.onRaceFinish?.(this.buildStandings());
    }
  }

  _interpolateRemoteVehicles(frameDt) {
    const now = performance.now();
    const blend = 1 - Math.exp(-14 * frameDt);
    for (let i = 0; i < this.vehicles.length; i++) {
      const v = this.vehicles[i];
      const st = v.state;
      const tgt = this._remoteTargets.get(v.id);
      if (tgt) {
        // Gentle dead-reckoning capped at 180ms so stale packets never overshoot walls
        const ageSec = Math.min(0.18, Math.max(0, (now - tgt.atMs) / 1000));
        const predX = tgt.x + tgt.vx * ageSec;
        const predZ = tgt.z + tgt.vz * ageSec;
        st.x += (predX - st.x) * blend;
        st.y += (tgt.y - st.y) * blend;
        st.z += (predZ - st.z) * blend;
        let dYaw = tgt.yaw - st.yaw;
        while (dYaw > Math.PI) dYaw -= Math.PI * 2;
        while (dYaw < -Math.PI) dYaw += Math.PI * 2;
        st.yaw += dYaw * blend;
      }
      const omega = st.speedMs / Math.max(0.25, st.car.wheelRadius);
      for (let w = 0; w < 4; w++) st.wheels[w].spinRad += omega * frameDt;
    }
  }

  buildStandings() {
    const sorted = [...this.vehicles].sort((a, b) => {
      if (a.state.finished && b.state.finished) return a.state.finishTimeMs - b.state.finishTimeMs;
      if (a.state.finished) return -1;
      if (b.state.finished) return 1;
      return b.state.totalProgress - a.state.totalProgress;
    });
    return sorted.map((v, idx) => ({
      rank: idx + 1,
      id: v.id,
      name: v.name,
      carName: v.state.car.name,
      engineName: v.state.engine.shortName,
      isLocal: v.isLocal,
      finished: v.state.finished,
      finishTimeMs: v.state.finishTimeMs,
      bestLapMs: v.state.bestLapMs,
      lap: v.state.lap,
      damage: Math.round(v.state.damage)
    }));
  }

  _updateGhostPlayback() {
    if (!this.ghostMesh || !this.ghostPlayback || !this.playerVehicle) return;
    const frames = this.ghostPlayback.frames;
    const lapMs = Math.max(0, this.raceTimeMs - (this.playerVehicle.state.lapStartMs || 0));
    const totalMs = frames[frames.length - 1][0];
    if (totalMs <= 0) return;
    const tMs = lapMs % totalMs;
    // Binary search for bracketing frames
    let lo = 0;
    let hi = frames.length - 1;
    while (lo < hi - 1) {
      const mid = (lo + hi) >> 1;
      if (frames[mid][0] <= tMs) lo = mid;
      else hi = mid;
    }
    const a = frames[lo];
    const b = frames[hi];
    const span = Math.max(1, b[0] - a[0]);
    const f = Math.max(0, Math.min(1, (tMs - a[0]) / span));
    this.ghostMesh.position.set(
      a[1] + (b[1] - a[1]) * f,
      a[2] + (b[2] - a[2]) * f,
      a[3] + (b[3] - a[3]) * f
    );
    let dYaw = b[4] - a[4];
    while (dYaw > Math.PI) dYaw -= Math.PI * 2;
    while (dYaw < -Math.PI) dYaw += Math.PI * 2;
    this.ghostMesh.rotation.set(0, a[4] + dYaw * f, 0, 'YXZ');
  }

  step(rawFrameDt, nowMs) {
    if (!this.scene || !this.playerVehicle) return;
    const frameDt = Math.min(rawFrameDt, 0.05);
    this.simTimeSec += frameDt;
    const instFps = Math.min(120, 1 / Math.max(0.008, rawFrameDt));
    this._fpsSmoothed = this._fpsSmoothed * 0.90 + instFps * 0.10;
    this._fpsEvalTimer += frameDt;
    if (this._fpsEvalTimer >= 1.5) {
      this._fpsEvalTimer = 0;
      if (this.phase === 'racing') {
        this.gameRenderer.stepAdaptiveScale?.(this._fpsSmoothed);
      }
    }

    const isMpClient = this.multiplayer.isMultiplayerActive() && !this.multiplayer.isHost;

    // Handle countdown
    if (this.phase === 'countdown') {
      if (!isMpClient) {
        this.countdown -= frameDt;
        const ceil = Math.ceil(this.countdown);
        if (ceil < this.lastBeepInt && ceil >= 1) {
          this.lastBeepInt = ceil;
          this.audio.playCountdownBeep(false);
        }
        if (this.countdown <= 0) {
          this.countdown = 0;
          this._goLightTimer = 0.95;
          this.phase = 'racing';
          this.audio.playCountdownBeep(true);
          this.onPhaseChange?.('racing');
        }
      }
      if (this.multiplayer.isHost) {
        this.multiplayer.broadcastRaceTick(this.vehicles.map((v) => v.state), {
          phase: this.phase, raceTimeMs: 0, countdown: this.countdown
        }, nowMs);
      }
    }

    // Handle local player input
    const localInput = this.input.sample();
    const pendingShift = this.input.consumeShift();
    if (pendingShift !== 0 && this.playerVehicle.state.transmissionMode === 'manual') {
      const shifted = applyGearShiftInput(this.playerVehicle.state, pendingShift);
      if (shifted) {
        this.audio.playShiftPop();
        this._emitShiftBackfire(this.playerVehicle);
      }
    }

    // Send input if MP client
    if (isMpClient && (this.phase === 'racing' || this.phase === 'countdown')) {
      this.multiplayer.sendLocalInput({ ...localInput, shiftUp: pendingShift > 0, shiftDown: pendingShift < 0 }, this.playerVehicle.state.lightsOn, nowMs);
    }

    // 60 Hz fixed-timestep simulation (Host or Offline)
    if (isMpClient) {
      this._interpolateRemoteVehicles(frameDt);
    } else if (this.phase === 'racing') {
      this.accumulator = Math.min(this.accumulator + frameDt, PHYSICS_DT * 3);
      let steps = 0;
      while (this.accumulator >= PHYSICS_DT && steps < 3) {
        this.raceTimeMs += PHYSICS_DT * 1000;
        this._stepPhysicsSubstep(localInput, PHYSICS_DT);
        this.accumulator -= PHYSICS_DT;
        steps++;
      }

      // Update traffic simulation in traffic mode
      if (this.trafficSys) {
        const tRes = this.trafficSys.step(frameDt, this.playerVehicle.state);
        if (tRes.impactImpulse > 2.2) {
          this.audio.playCollision(tRes.impactImpulse);
          this.cameraCtrl.addShake(Math.min(0.45, tRes.impactImpulse * 0.032));
          this.particles.emitSparks(this.playerVehicle.state.x, this.playerVehicle.state.y + 0.5, this.playerVehicle.state.z, 10);
        }
        if (tRes.nearMissTriggered) {
          this.audio.playNearMiss?.(tRes.combo);
        }
        for (let i = 0; i < this.trafficSys.cars.length; i++) {
          const tc = this.trafficSys.cars[i];
          const m = this.trafficMeshes[i];
          if (m) {
            m.position.set(tc.x, tc.y, tc.z);
            m.rotation.set(tc.pitch, tc.yaw, 0, 'YXZ');
          }
        }
      }

      // Ghost recording in Time Trial
      if (this.mode === 'time_trial') {
        const lapMs = Math.max(0, this.raceTimeMs - (this.playerVehicle.state.lapStartMs || 0));
        if (lapMs - this._lastGhostRecMs >= 100 && this.ghostRecFrames.length < 1500) {
          this._lastGhostRecMs = lapMs;
          const pv = this.playerVehicle.state;
          this.ghostRecFrames.push([
            Math.round(lapMs),
            Math.round(pv.x * 100) / 100,
            Math.round(pv.y * 100) / 100,
            Math.round(pv.z * 100) / 100,
            Math.round(pv.yaw * 1000) / 1000
          ]);
        }
        this._updateGhostPlayback();
      }

      if (this.multiplayer.isHost) {
        this.multiplayer.broadcastRaceTick(this.vehicles.map((v) => v.state), {
          phase: this.phase, raceTimeMs: this.raceTimeMs, countdown: 0
        }, nowMs);
      }
    }

    // Animate sky dome & Gulf sea shader
    this.skyMesh?.userData?.update?.(this.simTimeSec);
    if (this.waterUpdater) this.waterUpdater(this.simTimeSec);

    // Animate overhead gantry start/finish light pods
    if (this.gantryLights && this.gantryLights.length > 0) {
      if (this.phase === 'countdown') {
        const elapsed = Math.max(0, 3.2 - this.countdown);
        const litPods = Math.min(this.gantryLights.length, Math.floor((elapsed / 3.0) * (this.gantryLights.length + 0.5)));
        for (let p = 0; p < this.gantryLights.length; p++) {
          this.gantryLights[p].color.setHex(p < litPods ? 0xef4444 : 0x1f2937);
        }
      } else if (this._goLightTimer > 0) {
        this._goLightTimer -= frameDt;
        const hex = this._goLightTimer > 0 ? 0x22c55e : 0x1f2937;
        for (let p = 0; p < this.gantryLights.length; p++) {
          this.gantryLights[p].color.setHex(hex);
        }
      }
    }

    const doExhaust = nowMs - this._lastExhaustAt >= 48;
    const doDust = nowMs - this._lastDustAt >= 52;
    const doSkid = nowMs - this._lastSkidAt >= 55;
    const hasRain = this.weather && this.weather.rainIntensity > 0;

    for (let i = 0; i < this.vehicles.length; i++) {
      const v = this.vehicles[i];
      const st = v.state;
      updateVehicleVisual(v.mesh, st, this.simTimeSec, frameDt);

      // Blink briefly after auto/manual reset
      if (st.resetFlashTimer > 0) {
        v.mesh.root.visible = Math.floor(st.resetFlashTimer * 10) % 2 === 0;
      } else if (!v.mesh.root.visible) {
        v.mesh.root.visible = true;
      }

      if (doExhaust && v.mesh.exhaustLocalOffsets && v.mesh.exhaustLocalOffsets.length > 0) {
        const rpmFrac = Math.min(1, Math.max(0, (st.engineState.rpm - st.engine.idleRpm) / Math.max(1000, st.engine.redlineRpm - st.engine.idleRpm)));
        const emitProb = st.nitroActive ? 1.0 : (0.35 + rpmFrac * 0.65);
        if (Math.random() <= emitProb) {
          const exPositions = v.mesh.getExhaustWorldPositions(this._exhaustPosScratch);
          const backX = Math.sin(st.yaw);
          const backZ = Math.cos(st.yaw);
          const jetSpeed = 2.4 + rpmFrac * 4.8 + (st.nitroActive ? 5.2 : 0);
          const outVx = st.vx * 0.18 + backX * jetSpeed;
          const outVz = st.vz * 0.18 + backZ * jetSpeed;
          const intensity = st.nitroActive ? 1.0 : (0.26 + rpmFrac * 0.62);
          const tint = st.nitroActive ? 'nitro' : 'normal';
          for (let e = 0; e < exPositions.length; e++) {
            const ep = exPositions[e];
            this.particles.emitExhaust(ep.x, ep.y, ep.z, outVx, 0.25, outVz, intensity, tint);
            if (st.nitroActive && Math.random() < 0.35) {
              this.particles.emitSparks(ep.x, ep.y - 0.30, ep.z, 1, 0x38bdf8);
            }
          }
        }
      }

      if ((doDust || doSkid) && st.speedMs > 3.5) {
        const isDirt = st.surfaceType === 'dirt' || st.surfaceType === 'grass';
        const isSkid = st.skidIntensity > 0.30;
        const isSpray = hasRain && !isDirt && st.speedMs > 12;
        if (isSkid || (doDust && ((isDirt && st.speedMs > 6.5) || isSpray))) {
          const wheelPositions = v.mesh.getRearWheelWorldPositions(this._wheelPosScratch);
          const kind = isDirt ? 'dirt' : (isSpray && !isSkid ? 'spray' : 'smoke');
          const count = isSkid ? 2 : 1;
          for (let w = 0; w < wheelPositions.length; w++) {
            const wp = wheelPositions[w];
            if (doDust) this.particles.emitDust(wp.x, wp.y, wp.z, -st.vx, -st.vz, count, kind);
            if (doSkid && isSkid && st.speedMs > 6) {
              this.particles.emitSkid(wp.x, st.y, wp.z, st.yaw);
            }
          }
        }
      }
    }
    if (doExhaust) this._lastExhaustAt = nowMs;
    if (doDust) this._lastDustAt = nowMs;
    if (doSkid) this._lastSkidAt = nowMs;

    // Update camera with terrain / tunnel / building collision protection
    this.cameraCtrl.updateRaceCamera(this.playerVehicle.state, frameDt, this.track);
    if (this.sunLight && this.sunLight.castShadow) {
      const pv = this.playerVehicle.state;
      const sx = Math.round(pv.x / 2) * 2;
      const sy = Math.round(pv.y / 2) * 2;
      const sz = Math.round(pv.z / 2) * 2;
      this.sunLight.position.set(sx + 52, sy + 88, sz - 36);
      this.sunLight.target.position.set(sx, sy, sz);
    }

    this.particles.update(frameDt, this.cameraCtrl.camera.position);

    if (this.phase !== 'paused') {
      this.audio.update(this.playerVehicle.state);
    }

    this.gameRenderer.renderer.render(this.scene, this.cameraCtrl.camera);

    if (nowMs - this._lastHudAt >= 75) {
      this._lastHudAt = nowMs;
      this.onHudUpdate?.(this.getHudSnapshot());
    }
  }

  _computePlayerAssists(st) {
    const out = this._assistScratch;
    out.autoGas = this.assists.autoGas;
    out.brakeAssist = this.assists.brakeAssist;
    out.steerAssist = this.assists.steerAssist;
    out.suggestedBrake = 0;
    out.steerNudge = 0;
    if (!this.assists.brakeAssist && !this.assists.steerAssist) return null;

    if (this.assists.brakeAssist) {
      let maxC = 0;
      const look = [22, 42, 62];
      for (let i = 0; i < look.length; i++) {
        const s = this.track.sampleAtT((st.splineT + look[i] / this.track.totalLength) % 1);
        const c = Math.abs(s.curvature);
        if (c > maxC) maxC = c;
      }
      if (maxC > 0.008) {
        const mu = Math.max(0.5, this.track.baseGrip * this.weather.gripMul * st.car.tireGripMul * 0.85);
        const safeSpeed = Math.sqrt((mu * 9.81) / maxC);
        if (st.speedMs > safeSpeed + 3) {
          out.suggestedBrake = Math.min(0.75, (st.speedMs - safeSpeed) / 16);
        }
      }
    }

    if (this.assists.steerAssist && st.speedMs > 5) {
      const lookT = (st.splineT + Math.min(28, 10 + st.speedMs * 0.35) / this.track.totalLength) % 1;
      const sm = this.track.sampleAtT(lookT);
      const targetLat = this.track.isMedianAt(lookT)
        ? (this.track.medianHalf + (this.track.halfRoad - this.track.medianHalf) * 0.5)
        : 0;
      const tx = sm.x + sm.rx * targetLat;
      const tz = sm.z + sm.rz * targetLat;
      const desiredYaw = Math.atan2(-(tx - st.x), -(tz - st.z));
      let err = desiredYaw - st.yaw;
      while (err > Math.PI) err -= Math.PI * 2;
      while (err < -Math.PI) err += Math.PI * 2;
      out.steerNudge = Math.max(-0.28, Math.min(0.28, -err * 0.65));
    }
    return out;
  }

  _stepPhysicsSubstep(localInput, dtSec) {
    const allStates = this._allStatesScratch;
    allStates.length = this.vehicles.length;
    for (let i = 0; i < this.vehicles.length; i++) allStates[i] = this.vehicles[i].state;

    for (let i = 0; i < this.vehicles.length; i++) {
      const v = this.vehicles[i];
      const st = v.state;

      let ctrl;
      let assists = null;
      if (v.isLocal) {
        ctrl = localInput;
        st.lightsOn = this._manualLights ?? this.weather.lightsOnAuto;
        assists = this._computePlayerAssists(st);
      } else if (v.isAi) {
        ctrl = computeAiInput(v.aiBrain, st, this.track, allStates, this.weather.gripMul, dtSec);
        st.lightsOn = this.weather.lightsOnAuto;
      } else {
        const disconnected = this.multiplayer.disconnectedIds.has(v.id);
        st.isGhost = disconnected;
        if (disconnected) {
          ctrl = computeAiInput(v.fallbackAiBrain, st, this.track, allStates, this.weather.gripMul, dtSec);
        } else {
          const ri = this.multiplayer.remoteInputs.get(v.id);
          if (ri) {
            ctrl = ri;
            st.lightsOn = !!ri.lightsOn;
            if (ri.shiftUp) { applyGearShiftInput(st, 1); ri.shiftUp = false; }
            if (ri.shiftDown) { applyGearShiftInput(st, -1); ri.shiftDown = false; }
          } else {
            ctrl = { throttle: 0, brake: 0, steer: 0, handbrake: 0, nitro: 0 };
          }
        }
      }

      const trackInfo = updateVehicleOnTrack(this.track, st, this.totalLaps, this.raceTimeMs, this.weather.gripMul);

      // Fair auto-reset for player if stuck against wall or sustained wrong way
      if (v.isLocal && this.phase === 'racing') {
        if (st.wrongWay) st._wrongWayTimer = (st._wrongWayTimer || 0) + dtSec;
        else st._wrongWayTimer = Math.max(0, (st._wrongWayTimer || 0) - dtSec * 2);

        if (st.speedMs < 1.3 && (ctrl.throttle > 0.35 || st.offroadFactor > 0.9)) {
          st._stuckTimer = (st._stuckTimer || 0) + dtSec;
        } else {
          st._stuckTimer = Math.max(0, (st._stuckTimer || 0) - dtSec * 2);
        }

        if (st._wrongWayTimer > 4.2 || st._stuckTimer > 3.6) {
          resetVehicleToTrack(this.track, st);
          this.cameraCtrl.reset();
          this.onAutoReset?.(st._wrongWayTimer > 0 ? 'wrong_way' : 'stuck');
        }
      }

      if (trackInfo.impactImpulse > 2.2) {
        if (v.isLocal) {
          this.audio.playCollision(trackInfo.impactImpulse);
          this.cameraCtrl.addShake(Math.min(0.4, trackInfo.impactImpulse * 0.03));
        }
        this.particles.emitSparks(st.x, st.y, st.z, 8);
      }

      const res = stepVehiclePhysics(st, ctrl, {
        surfaceType: trackInfo.surfaceType,
        surfaceGrip: trackInfo.surfaceGrip,
        weatherGripMul: this.weather.gripMul,
        assists
      }, dtSec);

      if (res.shiftOccurred) {
        if (v.isLocal) this.audio.playShiftPop();
        this._emitShiftBackfire(v);
      }

      if (v.isLocal && trackInfo.sectorCrossed >= 0) {
        this.onSectorSplit?.(trackInfo.sectorCrossed, trackInfo.sectorTimeMs);
      }

      if (trackInfo.lapCompleted && v.isLocal) {
        this.audio.playLapChime(trackInfo.raceFinished);
        if (this.mode === 'time_trial' && this.ghostRecFrames.length >= 10) {
          const lapMs = st.bestLapMs;
          if (!this.bestGhostLapMs || lapMs <= this.bestGhostLapMs) {
            this.bestGhostLapMs = lapMs;
            this.bestGhostFrames = [...this.ghostRecFrames];
          }
          this.ghostRecFrames = [];
          this._lastGhostRecMs = -999;
        }
      }

      if (trackInfo.raceFinished && v.isLocal && !this._reportedFinish) {
        this._reportedFinish = true;
        this.phase = 'finished';
        this.onPhaseChange?.('finished');
        const standings = this.buildStandings();
        if (this.multiplayer.isHost) {
          this.multiplayer.broadcastRaceTick(this.vehicles.map((x) => x.state), {
            phase: 'finished', raceTimeMs: this.raceTimeMs, countdown: 0
          }, performance.now());
          const winner = standings[0];
          const scoresObj = {};
          standings.forEach((s) => { scoresObj[s.id] = s.finishTimeMs || Math.round(this.raceTimeMs); });
          this.multiplayer.finishGame(winner?.id || '', `قهرمان: ${winner?.name || ''}`, scoresObj);
        }
        this.onRaceFinish?.(standings, {
          recordedGhost: this.bestGhostFrames ? {
            lapMs: this.bestGhostLapMs,
            carId: st.carId,
            frames: this.bestGhostFrames
          } : null
        });
      }
    }

    // Car-to-car impulse collisions
    for (let i = 0; i < this.vehicles.length; i++) {
      for (let j = i + 1; j < this.vehicles.length; j++) {
        const impact = resolveCarCollision(this.vehicles[i].state, this.vehicles[j].state);
        if (impact > 2.2) {
          const midX = (this.vehicles[i].state.x + this.vehicles[j].state.x) * 0.5;
          const midY = (this.vehicles[i].state.y + this.vehicles[j].state.y) * 0.5;
          const midZ = (this.vehicles[i].state.z + this.vehicles[j].state.z) * 0.5;
          this.particles.emitSparks(midX, midY, midZ, 12);
          if (this.vehicles[i].isLocal || this.vehicles[j].isLocal) {
            this.audio.playCollision(impact);
            this.cameraCtrl.addShake(Math.min(0.5, impact * 0.04));
          }
        }
      }
    }
  }

  _emitShiftBackfire(vehicleObj) {
    if (!vehicleObj || !vehicleObj.mesh || !this.particles) return;
    if (!vehicleObj.mesh.exhaustLocalOffsets || vehicleObj.mesh.exhaustLocalOffsets.length === 0) return;
    vehicleObj.mesh.triggerBackfire?.(0.15);
    const st = vehicleObj.state;
    const exPositions = vehicleObj.mesh.getExhaustWorldPositions(this._exhaustPosScratch);
    const backX = Math.sin(st.yaw);
    const backZ = Math.cos(st.yaw);
    for (let i = 0; i < exPositions.length; i++) {
      const ep = exPositions[i];
      this.particles.emitExhaust(ep.x, ep.y, ep.z, st.vx * 0.15 + backX * 7.5, 0.35, st.vz * 0.15 + backZ * 7.5, 0.95, 'shift');
      this.particles.emitSparks(ep.x, ep.y - 0.30, ep.z, 3, 0xff8c22);
    }
  }

  getHudSnapshot() {
    const pv = this.playerVehicle.state;
    const standings = this.buildStandings();
    const myRank = standings.find((s) => s.isLocal)?.rank || 1;
    const tf = this.trafficSys;
    return {
      phase: this.phase,
      mode: this.mode,
      countdown: this.countdown,
      speedKmh: Math.round(pv.speedMs * 3.6),
      rpm: Math.round(pv.engineState.rpm),
      redlineRpm: pv.engine.redlineRpm,
      gear: pv.engine.kind === 'ev' ? (pv.engineState.gear < 0 ? 'R' : 'D') : (pv.engineState.gear < 0 ? 'R' : (pv.engineState.gear === 0 ? 'N' : String(pv.engineState.gear))),
      boostBar: pv.engineState.boostBar,
      maxBoostBar: pv.engine.turbo?.maxBoostBar || 0,
      isEv: pv.engine.kind === 'ev',
      nitro: Math.round((pv.nitro / Math.max(1, pv.car.nitroCapacity)) * 100),
      damage: Math.round(pv.damage),
      fuel: Math.round(pv.engineState.fuelFrac * 100),
      lap: pv.lap,
      totalLaps: this.totalLaps,
      rank: myRank,
      totalCars: this.vehicles.length,
      raceTimeMs: this.raceTimeMs,
      bestLapMs: pv.bestLapMs,
      wrongWay: pv.wrongWay,
      lightsOn: pv.lightsOn,
      transmissionMode: pv.transmissionMode,
      driftAngleDeg: Math.round(Math.abs(pv.driftAngleDeg || 0)),
      nitroActive: !!pv.nitroActive,
      trafficScore: tf ? tf.score : 0,
      trafficCombo: tf ? tf.combo : 0,
      trafficEvent: tf && tf.lastEventTimer > 0 ? tf.lastEventText : '',
      fps: Math.round(this._fpsSmoothed),
      standings,
      positions: this._getHudPositions()
    };
  }

  _getHudPositions() {
    const out = this._hudPositionsScratch;
    out.length = this.vehicles.length;
    for (let i = 0; i < this.vehicles.length; i++) {
      const v = this.vehicles[i];
      if (!out[i]) {
        out[i] = { x: v.state.x, z: v.state.z, isLocal: v.isLocal, color: v.hudColor };
      } else {
        out[i].x = v.state.x;
        out[i].z = v.state.z;
        out[i].isLocal = v.isLocal;
        out[i].color = v.hudColor;
      }
    }
    return out;
  }

  dispose() {
    this._reportedFinish = false;
    this._remoteTargets.clear();
    this.trafficSys = null;
    this.trafficMeshes = [];
    this.ghostPlayback = null;
    this.ghostMesh = null;
    this.ghostRecFrames = [];
    this.bestGhostFrames = null;
    this.bestGhostLapMs = 0;
    this.waterUpdater = null;
    if (this.scene) {
      disposeObject3D(this.scene);
      this.scene = null;
    }
    if (this.envRT) {
      this.envRT.dispose();
      this.envRT = null;
    }
    this.skyMesh = null;
    this.gantryLights = [];
    this._goLightTimer = 0;
    this.vehicles = [];
    this.playerVehicle = null;
    this.particles = null;
    this.audio.silence();
  }
}
