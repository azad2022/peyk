/**
 * PEYK RACING — Core Race Simulation Manager
 *
 * Manages:
 *  - Decoupled 120 Hz fixed-timestep vehicle physics accumulator (frameDt clamped to 0.05s)
 *  - Modes: quick (vs AI), time_trial (solo), free_drive (endless), multiplayer (Host-Authoritative)
 *  - Countdown, lap timing, checkpoint/wrong-way detection, rankings, car-to-car collisions
 *  - Dynamic particle emissions (dust/tire smoke/sparks/rain) & camera tracking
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
import { buildTrackData, updateVehicleOnTrack } from './trackSystem.js';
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
    this.track = null;
    this.weather = null;
    this.particles = null;
    this.mode = 'quick';
    this.totalLaps = 2;
    this.difficulty = getDifficultyById('medium');
    this.phase = 'idle'; // countdown | racing | paused | finished
    this.countdown = 3.2;
    this.lastBeepInt = 4;
    this.raceTimeMs = 0;
    this.accumulator = 0;
    this.simTimeSec = 0;

    this.vehicles = []; // [{ state, mesh, aiBrain, name, isPlayer, playerId }]
    this.playerVehicle = null;
    this.minimapBounds = null;
    this.onHudUpdate = null;
    this.onRaceFinish = null;
    this.onPhaseChange = null;
    this._lastHudAt = 0;
    this._lastDustAt = 0;
    this._manualLights = null;
    this._fpsSmoothed = 60;
    this._fpsEvalTimer = 0;
    this._allStatesScratch = [];
    this._hudPositionsScratch = [];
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
      localPlayer = { id: 'player', name: 'شما', carId: 'rally_awd', engineId: 'i4_turbo', paintId: 'amber', rimId: 'rally_dish' },
      mpPlayers = null
    } = config;

    this.mode = mode;
    this.totalLaps = mode === 'free_drive' ? 0 : laps;
    this.difficulty = getDifficultyById(difficulty);
    this.weather = getWeatherById(weatherId);
    const trackDef = getTrackById(trackId);
    this.track = buildTrackData(trackDef, 280);

    // Build Three.js scene & lighting
    this.scene = new THREE.Scene();
    const lightRefs = this.gameRenderer.applyWeatherLighting(this.scene, this.weather, quality);
    this.sunLight = lightRefs.sun;
    this.envRT = lightRefs.envRT;

    const sky = buildSkyDome(this.weather);
    this.scene.add(sky);

    const envGroup = buildTrackEnvironment(this.track, this.weather, quality);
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
      if (mode === 'quick') {
        // Choose 3 distinct competitive AI cars near player's class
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

    // Spawn vehicles on staggered starting grid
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

    this.phase = mode === 'free_drive' ? 'racing' : 'countdown';
    this.countdown = mode === 'free_drive' ? 0 : 3.2;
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
      // Smooth blend position to prevent snapping on Wi-Fi jitter
      const lerp = isPatch ? 0.55 : 0.72;
      st.x += (s.x - st.x) * lerp;
      st.y += (s.y - st.y) * lerp;
      st.z += (s.z - st.z) * lerp;
      st.vx = s.vx;
      st.vz = s.vz;
      let dYaw = s.yw - st.yaw;
      while (dYaw > Math.PI) dYaw -= Math.PI * 2;
      while (dYaw < -Math.PI) dYaw += Math.PI * 2;
      st.yaw += dYaw * lerp;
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
      // Estimate wheel spin visually on client
      const omega = st.speedMs / Math.max(0.25, st.car.wheelRadius);
      for (let w = 0; w < 4; w++) st.wheels[w].spinRad += omega * 0.05;
    }

    if (packet.ph === 'finished' && !this._reportedFinish) {
      this._reportedFinish = true;
      this.onRaceFinish?.(this.buildStandings());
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
      if (shifted) this.audio.playShiftPop();
    }

    // Send input if MP client
    if (isMpClient && (this.phase === 'racing' || this.phase === 'countdown')) {
      this.multiplayer.sendLocalInput({ ...localInput, shiftUp: pendingShift > 0, shiftDown: pendingShift < 0 }, this.playerVehicle.state.lightsOn, nowMs);
    }

    // 60 Hz fixed-timestep simulation (Host or Offline) — capped to 3 substeps to prevent FPS spiral
    if (!isMpClient && this.phase === 'racing') {
      this.accumulator = Math.min(this.accumulator + frameDt, PHYSICS_DT * 3);
      let steps = 0;
      while (this.accumulator >= PHYSICS_DT && steps < 3) {
        this.raceTimeMs += PHYSICS_DT * 1000;
        this._stepPhysicsSubstep(localInput, PHYSICS_DT);
        this.accumulator -= PHYSICS_DT;
        steps++;
      }
      if (this.multiplayer.isHost) {
        this.multiplayer.broadcastRaceTick(this.vehicles.map((v) => v.state), {
          phase: this.phase, raceTimeMs: this.raceTimeMs, countdown: 0
        }, nowMs);
      }
    }

    // Update 3D car meshes & dust/smoke particles
    for (let i = 0; i < this.vehicles.length; i++) {
      const v = this.vehicles[i];
      updateVehicleVisual(v.mesh, v.state, this.simTimeSec);

      // Tire smoke / desert dust emission
      if (nowMs - this._lastDustAt > 55) {
        const isDirt = v.state.surfaceType === 'dirt' || v.state.surfaceType === 'grass';
        if ((v.state.skidIntensity > 0.35 || (isDirt && v.state.speedMs > 9)) && v.state.speedMs > 3) {
          this.particles.emitDust(v.state.x, v.state.y, v.state.z, -v.state.vx, -v.state.vz, 1);
        }
      }
    }
    if (nowMs - this._lastDustAt > 55) this._lastDustAt = nowMs;

    // Update camera & texel-snapped shadow light tracking player car (stops shimmer & wasted GPU work)
    this.cameraCtrl.updateRaceCamera(this.playerVehicle.state, frameDt);
    if (this.sunLight && this.sunLight.castShadow) {
      const pv = this.playerVehicle.state;
      const sx = Math.round(pv.x / 2) * 2;
      const sy = Math.round(pv.y / 2) * 2;
      const sz = Math.round(pv.z / 2) * 2;
      this.sunLight.position.set(sx + 52, sy + 88, sz - 36);
      this.sunLight.target.position.set(sx, sy, sz);
    }

    // Update rain, dust, sparks
    this.particles.update(frameDt, this.cameraCtrl.camera.position);

    // Audio telemetry
    if (this.phase !== 'paused') {
      this.audio.update(this.playerVehicle.state);
    }

    // Render frame
    this.gameRenderer.renderer.render(this.scene, this.cameraCtrl.camera);

    // Throttled HUD updates (~13 Hz keeps DOM crisp without hurting WebGL frame pacing)
    if (nowMs - this._lastHudAt >= 75) {
      this._lastHudAt = nowMs;
      this.onHudUpdate?.(this.getHudSnapshot());
    }
  }

  _stepPhysicsSubstep(localInput, dtSec) {
    const allStates = this._allStatesScratch;
    allStates.length = this.vehicles.length;
    for (let i = 0; i < this.vehicles.length; i++) allStates[i] = this.vehicles[i].state;

    for (let i = 0; i < this.vehicles.length; i++) {
      const v = this.vehicles[i];
      const st = v.state;

      let ctrl;
      if (v.isLocal) {
        ctrl = localInput;
        st.lightsOn = this._manualLights ?? this.weather.lightsOnAuto;
      } else if (v.isAi) {
        ctrl = computeAiInput(v.aiBrain, st, this.track, allStates, this.weather.gripMul, dtSec);
        st.lightsOn = this.weather.lightsOnAuto;
      } else {
        // Remote player in Host-Authoritative Multiplayer
        const disconnected = this.multiplayer.disconnectedIds.has(v.id);
        st.isGhost = disconnected;
        if (disconnected) {
          // Temporary AI ghost takeover so race continues seamlessly until reconnect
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

      // Wall impact audio & sparks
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
        weatherGripMul: this.weather.gripMul
      }, dtSec);

      if (v.isLocal && res.shiftOccurred) {
        this.audio.playShiftPop();
      }

      if (trackInfo.lapCompleted && v.isLocal) {
        this.audio.playLapChime(trackInfo.raceFinished);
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
        this.onRaceFinish?.(standings);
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

  getHudSnapshot() {
    const pv = this.playerVehicle.state;
    const standings = this.buildStandings();
    const myRank = standings.find((s) => s.isLocal)?.rank || 1;
    return {
      phase: this.phase,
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
    if (this.scene) {
      disposeObject3D(this.scene);
      this.scene = null;
    }
    if (this.envRT) {
      this.envRT.dispose();
      this.envRT = null;
    }
    this.vehicles = [];
    this.playerVehicle = null;
    this.particles = null;
    this.audio.silence();
  }
}
