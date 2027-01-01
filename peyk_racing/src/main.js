/**
 * PEYK RACING — Main Application Orchestrator
 * Wires together WebGL2 renderer, 3D Garage, RaceSession, MultiplayerManager,
 * AudioEngine, InputController, Storage, Minimap, and Persian RTL UI.
 */

import * as THREE from '../libs/three.module.js';
import {
  AI_DIFFICULTIES,
  CAREER_EVENTS,
  CAR_COSTS,
  CARS,
  ENGINE_COSTS,
  ENGINES,
  PAINTS,
  RIMS,
  TRACKS,
  WEATHERS,
  getCarById,
  getEngineById,
  getPaintByHexOrId,
  getRimById,
  getTrackById,
  isEngineCompatible
} from './data.js';
import { createGameRenderer, QUALITY_PRESETS } from './renderer.js';
import { CAMERA_LABELS, CameraController } from './cameraSystem.js';
import { AudioEngine } from './audioSystem.js';
import { InputController } from './controls.js';
import { GarageScene, drawDynoChart } from './garage.js';
import { RaceSession } from './raceManager.js';
import {
  DEFAULT_PROFILE,
  isItemUnlocked,
  loadGhost,
  loadProfile,
  recordRaceResult,
  recordSectorBest,
  saveGhost,
  saveProfile,
  tryUnlockItem
} from './storage.js';
import { MultiplayerManager } from './multiplayer.js';

const $ = (id) => document.getElementById(id);

function fmtMs(ms) {
  if (!ms || ms <= 0) return '--:--';
  const totalSec = ms / 1000;
  const m = Math.floor(totalSec / 60);
  const s = Math.floor(totalSec % 60);
  const t = Math.floor((ms % 1000) / 100);
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}.${t}`;
}

function showToast(msg, durationMs = 2400) {
  const el = $('toast');
  if (!el) return;
  el.textContent = msg;
  el.classList.remove('hidden');
  clearTimeout(showToast._t);
  showToast._t = setTimeout(() => el.classList.add('hidden'), durationMs);
}

class PeykRacingApp {
  constructor() {
    this.profile = { ...DEFAULT_PROFILE, bestLaps: {}, bestRaces: {} };
    this.activeView = 'menu'; // menu | garage | race
    this.pendingMode = 'quick';
    this.returnToLobbyFromGarage = false;

    const canvas = $('game-canvas');
    this.camera = new THREE.PerspectiveCamera(
      58,
      Math.max(1, window.innerWidth) / Math.max(1, window.innerHeight),
      0.2,
      950
    );
    this.cameraCtrl = new CameraController(this.camera);
    this.gameRenderer = createGameRenderer(
      canvas,
      this.profile.quality,
      () => showToast('ارتباط WebGL موقتاً قطع شد...'),
      () => showToast('گرافیک بازی بازیابی شد')
    );

    this.audio = new AudioEngine();
    this.input = new InputController({
      onInteract: () => this.audio.unlock(),
      onCycleCamera: () => {
        const m = this.cameraCtrl.cycleMode();
        this.profile.cameraMode = m;
        $('btn-hud-cam').textContent = CAMERA_LABELS[m];
        saveProfile(this.profile);
      },
      onToggleLights: () => {
        this.race.toggleLights();
      },
      onResetVehicle: () => {
        if (this.activeView === 'race') {
          this.race.resetPlayerToTrack();
          showToast('خودرو به مرکز مسیر بازگشت', 1400);
        }
      },
      onPauseToggle: () => {
        if (this.activeView !== 'race') return;
        if (this.race.phase === 'paused') this._resumeRace();
        else this._pauseRace();
      }
    });

    this.mp = new MultiplayerManager({
      onInit: (info) => this._onMpInit(info),
      onLobbyUpdate: (players, cfg) => this._renderLobby(players, cfg),
      onStartRace: (pkt) => this._startMultiplayerRace(pkt),
      onRemoteState: (pkt, isPatch) => this.race.applyRemoteSnapshot(pkt, isPatch),
      onPlayerDisconnected: () => showToast('یک بازیکن موقتاً قطع شد — خودرو به‌صورت شبح ادامه می‌دهد'),
      onPlayerReconnected: () => showToast('بازیکن دوباره متصل شد!'),
      onPlayerLeft: () => showToast('یک بازیکن مسابقه را ترک کرد'),
      onVersionMismatch: (msg) => {
        const el = $('lobby-ver-error');
        if (el) { el.textContent = msg; el.classList.remove('hidden'); }
        showToast(msg, 3600);
      },
      onRematch: () => {
        $('results-modal')?.classList.add('hidden');
        this.race.dispose();
        this._showScreen('menu');
        this._openLobby();
        showToast('بازگشت به لابی برای مسابقه مجدد');
      }
    });

    this.garage = new GarageScene(this.gameRenderer, this.cameraCtrl);
    this.race = new RaceSession(this.gameRenderer, this.cameraCtrl, this.audio, this.input, this.mp);
    this.race.onHudUpdate = (snap) => this._updateHud(snap);
    this.race.onPhaseChange = (ph) => this._onRacePhaseChange(ph);
    this.race.onRaceFinish = (standings, extra) => this._onRaceFinish(standings, extra);
    this.race.onSectorSplit = (sIdx, sMs) => this._onSectorSplit(sIdx, sMs);
    this.race.onAutoReset = (reason) => {
      showToast(reason === 'wrong_way' ? 'مسیر اشتباه — بازگشت خودکار به جاده' : 'گیر کردن خودرو — بازگشت خودکار به جاده', 1800);
    };

    this._countdownHideTimer = null;
    this._splitHideTimer = null;
    this._hudCache = {};
    this._activeCareerEvent = null;
    this._minimapCache = { trackId: null, canvas: null, scale: 1, ox: 0, oz: 0 };
    this.lastFrameMs = performance.now();
    this._bindEvents();
    this._setupGarageOrbitDrag(canvas);

    // Attach viewport & visibility listeners immediately (handles portrait -> landscape rotation on launch)
    window.addEventListener('resize', () => this.gameRenderer.resize(this.camera));
    window.addEventListener('orientationchange', () => {
      setTimeout(() => this.gameRenderer.resize(this.camera), 120);
    });
    document.addEventListener('visibilitychange', () => {
      if (document.hidden && this.activeView === 'race' && this.race.phase === 'racing' && !this.mp.isMultiplayerActive()) {
        this._pauseRace();
      } else if (document.hidden) {
        this.audio.silence();
      }
    });
    const cleanup = () => {
      if (this._cleanedUp) return;
      this._cleanedUp = true;
      try { this.race.dispose(); } catch { /* noop */ }
      try { this.garage.dispose(); } catch { /* noop */ }
      try { this.audio.dispose?.(); } catch { /* noop */ }
      try { this.gameRenderer.dispose(); } catch { /* noop */ }
    };
    window.addEventListener('pagehide', cleanup);
    window.addEventListener('beforeunload', cleanup);

    // Show menu & start render loop IMMEDIATELY so storage RPC never stalls startup
    this.mp.init();
    this._syncGarageCar();
    this._refreshProfileHeader();
    this._showScreen('menu');
    this._bootstrap();
    requestAnimationFrame((t) => this._loop(t));
  }

  async _bootstrap() {
    try {
      const loaded = await loadProfile();
      if (!loaded) return;
      this.profile = loaded;
      const car = getCarById(this.profile.carId);
      if (!isEngineCompatible(car, this.profile.engineId)) {
        this.profile.engineId = car.defaultEngine;
      }
      this.gameRenderer.applyQuality(this.profile.quality);
      this.gameRenderer.resize(this.camera);
      this.audio.setVolume(this.profile.volume);
      this.audio.setEngineVolume?.(this.profile.engineVolume ?? 0.72);
      this.audio.setSfxVolume?.(this.profile.sfxVolume ?? 0.78);
      this.audio.hapticsEnabled = this.profile.hapticsEnabled;
      this.cameraCtrl.setMode(this.profile.cameraMode || 0);
      this.input.setControlMode(this.profile.controlMode || 'buttons');
      this.input.setSensitivity(this.profile.steeringSensitivity ?? 1.0);
      this.input.setAutoGas(!!this.profile.autoGas);
      this.input.setTiltEnabled(!!this.profile.tiltEnabled);
      if (this.activeView === 'menu' || this.activeView === 'garage') {
        this._syncGarageCar();
        this._refreshProfileHeader();
        if (this.activeView === 'garage') this._renderGarageUI();
      }
      if (!this.profile.tutorialDone && this.activeView === 'menu' && !this.mp.isMultiplayerActive()) {
        $('tutorial-modal')?.classList.remove('hidden');
      }
    } catch (err) {
      window.PeykGame?.log?.('WARN', `Profile hydration failed: ${err?.message || err}`);
    }
  }

  _bindEvents() {
    const click = () => this.audio.playUiClick?.();
    // Menu
    $('btn-career').onclick = () => { click(); this._openCareer(); };
    $('btn-quick-race').onclick = () => { click(); this._openSetup('quick'); };
    $('btn-traffic').onclick = () => { click(); this._openSetup('traffic'); };
    $('btn-time-trial').onclick = () => { click(); this._openSetup('time_trial'); };
    $('btn-free-drive').onclick = () => { click(); this._openSetup('free_drive'); };
    $('btn-multiplayer').onclick = () => { click(); this._openLobby(); };
    $('btn-garage').onclick = () => { click(); this.returnToLobbyFromGarage = false; this._openGarage(); };
    $('btn-settings').onclick = () => { click(); this._openSettings(); };
    $('btn-tutorial').onclick = () => { click(); $('tutorial-modal').classList.remove('hidden'); };

    // Tutorial & Career modals
    $('btn-tutorial-close').onclick = () => {
      click();
      this.profile.tutorialDone = true;
      saveProfile(this.profile);
      $('tutorial-modal').classList.add('hidden');
    };
    $('btn-tutorial-ok').onclick = () => {
      click();
      this.profile.tutorialDone = true;
      saveProfile(this.profile);
      $('tutorial-modal').classList.add('hidden');
    };
    $('btn-career-close').onclick = () => { click(); $('career-modal').classList.add('hidden'); };
    $('career-modal').onclick = (e) => { if (e.target === $('career-modal')) $('career-modal').classList.add('hidden'); };

    // Garage
    $('btn-garage-back').onclick = () => {
      if (this.returnToLobbyFromGarage) {
        this._showScreen('menu');
        this._openLobby();
      } else {
        this._showScreen('menu');
      }
    };
    $('btn-rev-audio').onclick = () => {
      this.audio.playGarageRev(getEngineById(this.profile.engineId));
    };
    $('btn-garage-race').onclick = () => {
      if (this.returnToLobbyFromGarage) {
        this._showScreen('menu');
        this._openLobby();
      } else {
        this._openSetup('quick');
      }
    };

    // Setup modal
    $('btn-setup-close').onclick = () => $('setup-modal').classList.add('hidden');
    $('setup-modal').onclick = (e) => { if (e.target === $('setup-modal')) $('setup-modal').classList.add('hidden'); };
    $('btn-setup-start').onclick = () => {
      $('setup-modal').classList.add('hidden');
      this._startSingleRace(this.pendingMode);
    };

    // Lobby modal
    $('btn-lobby-close').onclick = () => $('lobby-modal').classList.add('hidden');
    $('lobby-modal').onclick = (e) => { if (e.target === $('lobby-modal')) $('lobby-modal').classList.add('hidden'); };
    $('btn-lobby-garage').onclick = () => {
      $('lobby-modal').classList.add('hidden');
      this.returnToLobbyFromGarage = true;
      this._openGarage();
    };
    $('btn-lobby-ready').onclick = () => {
      const me = this.mp.players.get(this.mp.localPlayerId);
      const next = !(me?.ready);
      this.mp.sendLobbySelection({
        ready: next,
        carId: this.profile.carId,
        engineId: this.profile.engineId,
        paintId: this.profile.paintId,
        rimId: this.profile.rimId
      });
      $('btn-lobby-ready').textContent = next ? 'لغو آمادگی' : 'آماده‌ام';
    };
    $('btn-lobby-start').onclick = () => {
      const ok = this.mp.broadcastStartRace();
      if (!ok) {
        const chk = this.mp.canHostStartRace();
        showToast(chk.reason || 'امکان شروع وجود ندارد');
      }
    };

    // Settings
    $('btn-settings-close').onclick = () => {
      saveProfile(this.profile);
      $('settings-modal').classList.add('hidden');
    };
    $('settings-modal').onclick = (e) => {
      if (e.target === $('settings-modal')) {
        saveProfile(this.profile);
        $('settings-modal').classList.add('hidden');
      }
    };
    $('set-engine-vol').oninput = (e) => {
      const v = Number(e.target.value) / 100;
      this.profile.engineVolume = v;
      this.audio.setEngineVolume?.(v);
    };
    $('set-sfx-vol').oninput = (e) => {
      const v = Number(e.target.value) / 100;
      this.profile.sfxVolume = v;
      this.audio.setSfxVolume?.(v);
    };
    $('set-sens').oninput = (e) => {
      const v = Number(e.target.value) / 100;
      this.profile.steeringSensitivity = v;
      $('set-sens-val').textContent = v.toFixed(1);
      this.input.setSensitivity(v);
    };
    $('set-autogas').onclick = () => {
      this.profile.autoGas = !this.profile.autoGas;
      this.input.setAutoGas(this.profile.autoGas);
      $('set-autogas').classList.toggle('selected', this.profile.autoGas);
    };
    $('set-brake-assist').onclick = () => {
      this.profile.brakeAssist = !this.profile.brakeAssist;
      $('set-brake-assist').classList.toggle('selected', this.profile.brakeAssist);
    };
    $('set-steer-assist').onclick = () => {
      this.profile.steerAssist = !this.profile.steerAssist;
      $('set-steer-assist').classList.toggle('selected', this.profile.steerAssist);
    };
    $('set-tilt').onclick = () => {
      this.profile.tiltEnabled = !this.profile.tiltEnabled;
      this.input.setTiltEnabled(this.profile.tiltEnabled);
      $('set-tilt').textContent = this.profile.tiltEnabled ? 'فعال' : 'خاموش';
    };
    $('set-haptics').onclick = () => {
      this.profile.hapticsEnabled = !this.profile.hapticsEnabled;
      this.audio.hapticsEnabled = this.profile.hapticsEnabled;
      $('set-haptics').textContent = this.profile.hapticsEnabled ? 'فعال' : 'خاموش';
    };

    // HUD controls
    $('btn-hud-pause').onclick = () => this._pauseRace();
    $('btn-hud-cam').onclick = () => {
      const m = this.cameraCtrl.cycleMode();
      this.profile.cameraMode = m;
      $('btn-hud-cam').textContent = CAMERA_LABELS[m];
      saveProfile(this.profile);
    };
    $('btn-hud-lights').onclick = () => this.race.toggleLights();
    $('btn-hud-reset').onclick = () => {
      this.race.resetPlayerToTrack();
      showToast('خودرو به مرکز مسیر بازگشت', 1400);
    };
    $('btn-hud-reset-modal').onclick = () => {
      $('pause-modal').classList.add('hidden');
      this.race.resume();
      this.race.resetPlayerToTrack();
    };
    $('btn-finish-traffic').onclick = () => this.race.finishTrafficSession();
    $('btn-shift-up').onclick = () => this.input.queueShift(1);
    $('btn-shift-down').onclick = () => this.input.queueShift(-1);

    this.input.bindHoldButton($('btn-gas'), 'gas');
    this.input.bindHoldButton($('btn-brake'), 'brake');
    this.input.bindHoldButton($('btn-hb'), 'handbrake');
    this.input.bindHoldButton($('btn-nitro'), 'nitro');
    this.input.bindHoldButton($('btn-steer-left'), 'left');
    this.input.bindHoldButton($('btn-steer-right'), 'right');
    this.input.bindSteerSlider($('steer-slider-wrap'), $('steer-slider-knob'));

    // Pause modal
    $('btn-resume').onclick = () => this._resumeRace();
    $('btn-restart').onclick = () => {
      $('pause-modal').classList.add('hidden');
      this._startSingleRace(this.race.mode === 'multiplayer' ? 'quick' : this.race.mode, this._activeCareerEvent);
    };
    $('btn-quit-menu').onclick = () => {
      $('pause-modal').classList.add('hidden');
      this.race.dispose();
      this._showScreen('menu');
    };

    // Results modal
    $('btn-res-menu').onclick = () => {
      $('results-modal').classList.add('hidden');
      this.race.dispose();
      this._showScreen('menu');
    };
    $('btn-res-garage').onclick = () => {
      $('results-modal').classList.add('hidden');
      this.race.dispose();
      this._openGarage();
    };
    $('btn-res-replay').onclick = () => {
      $('results-modal').classList.add('hidden');
      if (this.race.mode === 'multiplayer') {
        this.mp.requestRematch();
      } else {
        this._startSingleRace(this.race.mode, this._activeCareerEvent);
      }
    };
  }

  _setupGarageOrbitDrag(canvas) {
    let dragging = false;
    let lastX = 0;
    let lastY = 0;
    canvas.addEventListener('pointerdown', (e) => {
      if (this.activeView !== 'garage' && this.activeView !== 'menu') return;
      dragging = true;
      lastX = e.clientX;
      lastY = e.clientY;
      this.cameraCtrl.autoOrbit = false;
    });
    window.addEventListener('pointermove', (e) => {
      if (!dragging) return;
      const dx = e.clientX - lastX;
      const dy = e.clientY - lastY;
      lastX = e.clientX;
      lastY = e.clientY;
      this.cameraCtrl.orbitYaw -= dx * 0.008;
      this.cameraCtrl.orbitPitch = Math.max(0.08, Math.min(0.75, this.cameraCtrl.orbitPitch + dy * 0.006));
    });
    window.addEventListener('pointerup', () => {
      dragging = false;
    });
    canvas.addEventListener('wheel', (e) => {
      if (this.activeView !== 'garage') return;
      this.cameraCtrl.orbitDist = Math.max(4.4, Math.min(9.0, this.cameraCtrl.orbitDist + e.deltaY * 0.004));
    }, { passive: true });
  }

  _closeAllModals() {
    document.querySelectorAll('.modal-backdrop').forEach((el) => el.classList.add('hidden'));
  }

  _showScreen(name) {
    this._closeAllModals();
    this.activeView = name;
    $('menu-screen').classList.toggle('hidden', name !== 'menu');
    $('garage-screen').classList.toggle('hidden', name !== 'garage');
    $('hud-screen').classList.toggle('hidden', name !== 'race');
    if (name === 'menu') {
      this.garage.resume();
      this.cameraCtrl.autoOrbit = true;
      this.cameraCtrl.orbitDist = 6.2;
      this._syncGarageCar();
      this._refreshProfileHeader();
    } else if (name === 'garage') {
      this.garage.resume();
      this.cameraCtrl.autoOrbit = true;
      this.cameraCtrl.orbitDist = 5.8;
      this._syncGarageCar();
      this._renderGarageUI();
    } else if (name === 'race') {
      this.garage.suspend();
    }
  }

  _refreshProfileHeader() {
    const stars = Object.values(this.profile.careerStars || {}).reduce((a, b) => a + (Number(b) || 0), 0);
    const maxStars = CAREER_EVENTS.length * 3;
    $('stat-coins').textContent = String(this.profile.coins || 0);
    $('stat-stars').textContent = `${stars}/${maxStars}`;
    $('stat-wins').textContent = String(this.profile.wins || 0);
    $('stat-points').textContent = String(this.profile.totalPoints || 0);
    const car = getCarById(this.profile.carId);
    const eng = getEngineById(this.profile.engineId);
    $('menu-car-name').textContent = car.name;
    $('menu-car-spec').textContent = `${eng.shortName} • ${eng.maxHp} HP • ${car.drivetrain}`;
  }

  _openCareer() {
    const totalStars = Object.values(this.profile.careerStars || {}).reduce((a, b) => a + (Number(b) || 0), 0);
    $('career-stars-total').textContent = `${totalStars}/${CAREER_EVENTS.length * 3}`;
    const grid = $('career-grid');
    grid.innerHTML = '';
    CAREER_EVENTS.forEach((ev) => {
      const tr = getTrackById(ev.trackId);
      const earned = this.profile.careerStars?.[ev.id] || 0;
      const starStr = `${'★'.repeat(earned)}${'☆'.repeat(Math.max(0, 3 - earned))}`;
      const card = document.createElement('div');
      card.className = `career-card ${earned >= 3 ? 'done' : ''}`;
      card.innerHTML = `
        <div class="c-stars">${starStr}</div>
        <div class="c-title">${ev.title}</div>
        <div class="c-desc">${ev.desc}</div>
        <div class="c-meta">${tr.name} • ${ev.laps} دور • هدف ${ev.targetTimeSec}s • 🪙${ev.rewardCoins}</div>
      `;
      card.onclick = () => {
        $('career-modal').classList.add('hidden');
        this.profile.trackId = ev.trackId;
        this.profile.weatherId = ev.weatherId;
        this.profile.laps = ev.laps;
        this.profile.difficulty = ev.difficulty;
        this._activeCareerEvent = ev;
        this._startSingleRace('career', ev);
      };
      grid.appendChild(card);
    });
    $('career-modal').classList.remove('hidden');
  }

  _syncGarageCar() {
    const car = getCarById(this.profile.carId);
    const paint = getPaintByHexOrId(this.profile.paintId || car.defaultColor);
    const rim = getRimById(this.profile.rimId || car.defaultRim);
    this.garage.setVehicle(car, paint, rim, this.profile.quality);
  }

  _renderGarageUI() {
    const car = getCarById(this.profile.carId);
    const engine = getEngineById(this.profile.engineId);
    $('garage-coins').textContent = String(this.profile.coins || 0);

    // Cars (with coin unlock support)
    const carList = $('garage-car-list');
    carList.innerHTML = '';
    CARS.forEach((c) => {
      const unlocked = isItemUnlocked(this.profile, 'car', c.id);
      const cost = CAR_COSTS[c.id] || 0;
      const btn = document.createElement('button');
      btn.className = `chip ${c.id === car.id ? 'selected' : ''} ${unlocked ? '' : 'locked'}`;
      btn.textContent = unlocked ? c.name : `🔒 ${c.name} (${cost})`;
      btn.onclick = () => {
        if (!unlocked) {
          const res = tryUnlockItem(this.profile, 'car', c.id, cost);
          if (!res.ok) { showToast(`برای خرید ${c.name} به ${cost} سکه نیاز دارید`); return; }
          this.audio.playRewardChime?.();
          showToast(`${c.name} آزاد شد!`);
        }
        this.profile.carId = c.id;
        if (!isEngineCompatible(c, this.profile.engineId)) {
          this.profile.engineId = c.defaultEngine;
        }
        this._syncGarageCar();
        this._renderGarageUI();
        saveProfile(this.profile);
        this.mp.sendLobbySelection({ carId: c.id, engineId: this.profile.engineId });
      };
      carList.appendChild(btn);
    });

    // Paints
    const paintList = $('garage-paint-list');
    paintList.innerHTML = '';
    PAINTS.forEach((p) => {
      const unlocked = isItemUnlocked(this.profile, 'paint', p.id);
      const cost = p.cost || 0;
      const sw = document.createElement('button');
      sw.className = `swatch ${p.id === this.profile.paintId ? 'selected' : ''} ${unlocked ? '' : 'locked'}`;
      sw.style.background = p.hex;
      sw.title = unlocked ? p.name : `${p.name} (${cost} سکه)`;
      sw.onclick = () => {
        if (!unlocked) {
          const res = tryUnlockItem(this.profile, 'paint', p.id, cost);
          if (!res.ok) { showToast(`برای رنگ ${p.name} به ${cost} سکه نیاز دارید`); return; }
          this.audio.playRewardChime?.();
          showToast(`رنگ ${p.name} خریداری شد!`);
        }
        this.profile.paintId = p.id;
        this.garage.updatePaint(p);
        this._renderGarageUI();
        saveProfile(this.profile);
        this.mp.sendLobbySelection({ paintId: p.id });
      };
      paintList.appendChild(sw);
    });

    // Rims
    const rimList = $('garage-rim-list');
    rimList.innerHTML = '';
    RIMS.forEach((r) => {
      const unlocked = isItemUnlocked(this.profile, 'rim', r.id);
      const cost = r.cost || 0;
      const btn = document.createElement('button');
      btn.className = `chip ${r.id === this.profile.rimId ? 'selected' : ''} ${unlocked ? '' : 'locked'}`;
      btn.textContent = unlocked ? r.name : `🔒 ${r.name} (${cost})`;
      btn.onclick = () => {
        if (!unlocked) {
          const res = tryUnlockItem(this.profile, 'rim', r.id, cost);
          if (!res.ok) { showToast(`برای رینگ ${r.name} به ${cost} سکه نیاز دارید`); return; }
          this.audio.playRewardChime?.();
          showToast(`رینگ ${r.name} خریداری شد!`);
        }
        this.profile.rimId = r.id;
        this.garage.updateRim(r);
        this._renderGarageUI();
        saveProfile(this.profile);
        this.mp.sendLobbySelection({ rimId: r.id });
      };
      rimList.appendChild(btn);
    });

    // Compatible Engines
    const engList = $('garage-engine-list');
    engList.innerHTML = '';
    car.compatibleEngines.forEach((eid) => {
      const e = ENGINES[eid];
      const unlocked = isItemUnlocked(this.profile, 'engine', eid);
      const cost = ENGINE_COSTS[eid] || 0;
      const div = document.createElement('div');
      div.className = `engine-card ${eid === engine.id ? 'selected' : ''} ${unlocked ? '' : 'locked'}`;
      const badge = e.kind === 'ev' ? 'برقی' : (e.turbo ? 'توربو/سوپرشارژ' : 'تنفس طبیعی');
      const lockTxt = unlocked ? '' : ` • 🔒 ${cost} سکه`;
      div.innerHTML = `<div class="e-title">${e.name}${lockTxt}</div><div class="e-meta">${e.maxHp} HP • ${e.maxTorqueNm} Nm • ${e.massKg} kg • ${badge}</div>`;
      div.onclick = () => {
        if (!unlocked) {
          const res = tryUnlockItem(this.profile, 'engine', eid, cost);
          if (!res.ok) { showToast(`برای خرید ${e.shortName} به ${cost} سکه نیاز دارید`); return; }
          this.audio.playRewardChime?.();
          showToast(`موتور ${e.shortName} نصب شد!`);
        }
        this.profile.engineId = eid;
        this.audio.playGarageRev(e);
        this._renderGarageUI();
        saveProfile(this.profile);
        this.mp.sendLobbySelection({ engineId: eid });
      };
      engList.appendChild(div);
    });

    const info = drawDynoChart($('dyno-canvas'), car, engine);
    if (info) {
      $('garage-weight-info').textContent = `وزن کل: ${info.massKg} kg • توزیع وزن جلو/عقب: ${info.wFront}% / ${info.wRear}% • انتقال قدرت: ${car.drivetrain}`;
    }

    const sr = car.statsRating;
    const rows = [
      ['شتاب', sr.accel],
      ['حداکثر سرعت', sr.topSpeed],
      ['فرمان‌پذیری', sr.handling],
      ['ترمز', sr.braking]
    ];
    $('garage-stats-bars').innerHTML = rows.map(([lbl, val]) => `
      <div class="stat-row">
        <span class="stat-label">${lbl}</span>
        <div class="stat-track"><div class="stat-fill" style="width:${val}%"></div></div>
        <span style="width:24px;text-align:left;font-weight:800;">${val}</span>
      </div>
    `).join('');
  }

  _openSetup(mode) {
    this.pendingMode = mode;
    this._activeCareerEvent = null;
    const titles = {
      quick: 'مسابقه سریع (تک‌نفره با هوش مصنوعی)',
      time_trial: 'تایم تریال (با شبح بهترین دور)',
      traffic: 'ترافیک و سبقت نزدیک (کمبو امتیاز)',
      free_drive: 'رانندگی آزاد در پیست'
    };
    $('setup-title').textContent = titles[mode] || titles.quick;
    const noLaps = mode === 'free_drive' || mode === 'traffic';
    $('setup-laps-wrap').style.display = noLaps ? 'none' : 'block';
    $('setup-diff-wrap').style.display = mode === 'quick' ? 'block' : 'none';

    const renderChips = () => {
      const tg = $('setup-tracks');
      tg.innerHTML = '';
      TRACKS.forEach((tr) => {
        const card = document.createElement('div');
        card.className = `track-card ${this.profile.trackId === tr.id ? 'selected' : ''}`;
        const bestLap = this.profile.bestLaps[tr.id];
        card.innerHTML = `<div class="t-name">${tr.name}</div><div class="t-sub">${tr.subtitle}</div><div class="t-rec">بهترین دور: ${fmtMs(bestLap)}</div>`;
        card.onclick = () => { this.profile.trackId = tr.id; renderChips(); };
        tg.appendChild(card);
      });

      const wg = $('setup-weather');
      wg.innerHTML = '';
      WEATHERS.forEach((w) => {
        const btn = document.createElement('button');
        btn.className = `chip ${this.profile.weatherId === w.id ? 'selected' : ''}`;
        btn.textContent = w.name;
        btn.onclick = () => { this.profile.weatherId = w.id; renderChips(); };
        wg.appendChild(btn);
      });

      const lg = $('setup-laps');
      lg.innerHTML = '';
      [1, 2, 3, 5].forEach((n) => {
        const btn = document.createElement('button');
        btn.className = `chip ${this.profile.laps === n ? 'selected' : ''}`;
        btn.textContent = `${n} دور`;
        btn.onclick = () => { this.profile.laps = n; renderChips(); };
        lg.appendChild(btn);
      });

      const dg = $('setup-diff');
      dg.innerHTML = '';
      AI_DIFFICULTIES.forEach((d) => {
        const btn = document.createElement('button');
        btn.className = `chip ${this.profile.difficulty === d.id ? 'selected' : ''}`;
        btn.textContent = d.name;
        btn.onclick = () => { this.profile.difficulty = d.id; renderChips(); };
        dg.appendChild(btn);
      });
    };
    renderChips();
    $('setup-modal').classList.remove('hidden');
  }

  _onMpInit(info) {
    if (info.isMultiplayer) {
      this._openLobby();
    }
  }

  _openLobby() {
    $('lobby-modal').classList.remove('hidden');
    this.mp.sendLobbySelection({
      carId: this.profile.carId,
      engineId: this.profile.engineId,
      paintId: this.profile.paintId,
      rimId: this.profile.rimId
    });
    this._renderLobby(this.mp.getPlayersList(), this.mp.lobbyConfig);
  }

  _renderLobby(players, cfg) {
    const active = this.mp.isMultiplayerActive();
    const listEl = $('lobby-player-list');
    listEl.innerHTML = '';

    if (!active) {
      $('lobby-status-msg').textContent = 'برای مسابقه چندنفره واقعی، بازی را از اتاق چندنفره Wi-Fi Direct در پیام‌رسان پیک اجرا کنید. (هیچ بازیکن جعلی AI اضافه نمی‌شود)';
      $('lobby-host-cfg').style.display = 'none';
      $('btn-lobby-ready').style.display = 'none';
      $('btn-lobby-start').style.display = 'none';
      return;
    }

    const chk = this.mp.canHostStartRace();
    $('lobby-status-msg').textContent = this.mp.isHost
      ? (chk.ok ? 'همه آماده‌اند — می‌توانید مسابقه را شروع کنید' : chk.reason)
      : 'در انتظار شروع مسابقه توسط میزبان...';

    players.forEach((p) => {
      const car = getCarById(p.carId);
      const eng = getEngineById(p.engineId);
      const row = document.createElement('div');
      row.className = 'player-row';
      const status = !p.connected ? 'قطع اتصال' : (p.isHost ? '👑 میزبان' : (p.ready ? '✅ آماده' : 'در حال انتخاب'));
      row.innerHTML = `<div><strong>${p.name}</strong> <span style="color:#94a3b8;font-size:11px;">(${car.name} • ${eng.shortName})</span></div><div style="font-size:12px;">${p.pingMs ? p.pingMs + 'ms • ' : ''}${status}</div>`;
      listEl.appendChild(row);
    });

    $('lobby-host-cfg').style.display = this.mp.isHost ? 'flex' : 'none';
    $('btn-lobby-ready').style.display = this.mp.isHost ? 'none' : 'inline-flex';
    $('btn-lobby-start').style.display = this.mp.isHost ? 'inline-flex' : 'none';
    $('btn-lobby-start').disabled = !chk.ok;

    if (this.mp.isHost) {
      const lt = $('lobby-tracks'); lt.innerHTML = '';
      TRACKS.forEach((t) => {
        const b = document.createElement('button');
        b.className = `chip ${cfg.trackId === t.id ? 'selected' : ''}`;
        b.textContent = t.name;
        b.onclick = () => this.mp.setHostLobbyConfig({ trackId: t.id });
        lt.appendChild(b);
      });
      const lw = $('lobby-weather'); lw.innerHTML = '';
      WEATHERS.forEach((w) => {
        const b = document.createElement('button');
        b.className = `chip ${cfg.weatherId === w.id ? 'selected' : ''}`;
        b.textContent = w.name;
        b.onclick = () => this.mp.setHostLobbyConfig({ weatherId: w.id });
        lw.appendChild(b);
      });
      const ll = $('lobby-laps'); ll.innerHTML = '';
      [1, 2, 3, 5].forEach((n) => {
        const b = document.createElement('button');
        b.className = `chip ${cfg.laps === n ? 'selected' : ''}`;
        b.textContent = `${n} دور`;
        b.onclick = () => this.mp.setHostLobbyConfig({ laps: n });
        ll.appendChild(b);
      });
    }
  }

  _openSettings() {
    const render = () => {
      const q = $('set-quality'); q.innerHTML = '';
      Object.entries(QUALITY_PRESETS).forEach(([key, preset]) => {
        const b = document.createElement('button');
        b.className = `chip ${this.profile.quality === key ? 'selected' : ''}`;
        b.textContent = preset.label;
        b.onclick = () => {
          this.profile.quality = key;
          this.gameRenderer.applyQuality(key);
          render();
        };
        q.appendChild(b);
      });

      const c = $('set-controls'); c.innerHTML = '';
      [['buttons', 'دکمه چپ/راست'], ['slider', 'اسلایدر فرمان']].forEach(([k, lbl]) => {
        const b = document.createElement('button');
        b.className = `chip ${this.profile.controlMode === k ? 'selected' : ''}`;
        b.textContent = lbl;
        b.onclick = () => {
          this.profile.controlMode = k;
          this.input.setControlMode(k);
          this._applyControlVisibility();
          render();
        };
        c.appendChild(b);
      });

      const tr = $('set-trans'); tr.innerHTML = '';
      [['auto', 'اتوماتیک'], ['manual', 'دستی']].forEach(([k, lbl]) => {
        const b = document.createElement('button');
        b.className = `chip ${this.profile.transmissionMode === k ? 'selected' : ''}`;
        b.textContent = lbl;
        b.onclick = () => {
          this.profile.transmissionMode = k;
          render();
        };
        tr.appendChild(b);
      });

      $('set-haptics').textContent = this.profile.hapticsEnabled ? 'فعال' : 'خاموش';
      $('set-engine-vol').value = String(Math.round((this.profile.engineVolume ?? 0.72) * 100));
      $('set-sfx-vol').value = String(Math.round((this.profile.sfxVolume ?? 0.78) * 100));
      $('set-sens').value = String(Math.round((this.profile.steeringSensitivity ?? 1.0) * 100));
      $('set-sens-val').textContent = (this.profile.steeringSensitivity ?? 1.0).toFixed(1);
      $('set-autogas').classList.toggle('selected', !!this.profile.autoGas);
      $('set-brake-assist').classList.toggle('selected', !!this.profile.brakeAssist);
      $('set-steer-assist').classList.toggle('selected', !!this.profile.steerAssist);
      $('set-tilt').textContent = this.profile.tiltEnabled ? 'فعال' : 'خاموش';
      $('set-tilt-lbl').textContent = this.input.tiltSupported
        ? 'کنترل با چرخش گوشی (سنسور آماده)'
        : 'کنترل با چرخش گوشی (سنسور هنوز دریافت نشده)';
    };
    render();
    $('settings-modal').classList.remove('hidden');
  }

  _applyControlVisibility() {
    const isSlider = this.profile.controlMode === 'slider';
    $('steer-buttons-wrap').classList.toggle('hidden', isSlider);
    $('steer-slider-wrap').classList.toggle('hidden', !isSlider);
    const showManual = this.profile.transmissionMode === 'manual' && getEngineById(this.profile.engineId).kind !== 'ev';
    $('manual-gear-row').style.display = showManual ? 'flex' : 'none';
  }

  async _startSingleRace(mode, careerEvent = null) {
    try {
      this._activeCareerEvent = careerEvent;
      saveProfile(this.profile);
      this._applyControlVisibility();
      $('btn-hud-cam').textContent = CAMERA_LABELS[this.cameraCtrl.mode];
      $('traffic-hud-badge').classList.toggle('hidden', mode !== 'traffic');
      this.gameRenderer.resize(this.camera);
      this._showScreen('race');
      const ghostData = mode === 'time_trial' ? await loadGhost(this.profile.trackId) : null;
      this.race.start({
        mode,
        trackId: this.profile.trackId,
        weatherId: this.profile.weatherId,
        laps: this.profile.laps,
        difficulty: this.profile.difficulty,
        quality: this.profile.quality,
        transmissionMode: this.profile.transmissionMode,
        careerEvent,
        ghostData,
        assists: {
          autoGas: this.profile.autoGas,
          brakeAssist: this.profile.brakeAssist,
          steerAssist: this.profile.steerAssist
        },
        localPlayer: {
          id: 'player',
          name: 'شما',
          carId: this.profile.carId,
          engineId: this.profile.engineId,
          paintId: this.profile.paintId,
          rimId: this.profile.rimId
        }
      });
    } catch (err) {
      window.PeykGame?.log?.('ERROR', `Race start failed: ${err?.message || err}`);
      showToast('خطا در شروع مسابقه — بازگشت به منو');
      this.race.dispose();
      this._showScreen('menu');
    }
  }

  _startMultiplayerRace(pkt) {
    try {
      $('lobby-modal').classList.add('hidden');
      $('traffic-hud-badge').classList.add('hidden');
      this._applyControlVisibility();
      $('btn-hud-cam').textContent = CAMERA_LABELS[this.cameraCtrl.mode];
      this.gameRenderer.resize(this.camera);
      this._showScreen('race');
      this.race.start({
        mode: 'multiplayer',
        trackId: pkt.cfg?.trackId || 'mountain',
        weatherId: pkt.cfg?.weatherId || 'sunny',
        laps: pkt.cfg?.laps || 2,
        worldSeed: pkt.worldSeed || pkt.cfg?.worldSeed || 202607,
        quality: this.profile.quality,
        transmissionMode: this.profile.transmissionMode,
        assists: {
          autoGas: this.profile.autoGas,
          brakeAssist: this.profile.brakeAssist,
          steerAssist: this.profile.steerAssist
        },
        mpPlayers: pkt.players || []
      });
    } catch (err) {
      window.PeykGame?.log?.('ERROR', `Multiplayer race start failed: ${err?.message || err}`);
      showToast('خطا در شروع مسابقه چندنفره');
      this.race.dispose();
      this._showScreen('menu');
    }
  }

  _pauseRace() {
    this.race.pause();
    $('pause-modal').classList.remove('hidden');
  }

  _resumeRace() {
    $('pause-modal').classList.add('hidden');
    this.race.resume();
  }

  _onSectorSplit(sectorIdx, sectorMs) {
    const res = recordSectorBest(this.profile, this.race.track.id, sectorIdx, sectorMs);
    const el = $('split-banner');
    if (!el) return;
    let txt = `سکتور ${sectorIdx + 1}: ${fmtMs(sectorMs)}`;
    el.className = 'split-banner';
    if (res.deltaMs !== 0) {
      const sign = res.deltaMs > 0 ? '+' : '−';
      txt += `  (${sign}${(Math.abs(res.deltaMs) / 1000).toFixed(2)}s)`;
      el.classList.add(res.deltaMs < 0 ? 'fast' : 'slow');
    } else if (res.isBest) {
      el.classList.add('fast');
    }
    el.textContent = txt;
    el.classList.remove('hidden');
    clearTimeout(this._splitHideTimer);
    this._splitHideTimer = setTimeout(() => el.classList.add('hidden'), 1800);
  }

  _onRacePhaseChange(phase) {
    const cd = $('countdown-banner');
    clearTimeout(this._countdownHideTimer);
    if (phase === 'countdown') {
      cd.classList.remove('hidden');
    } else if (phase === 'racing') {
      cd.textContent = 'شروع!';
      cd.classList.remove('hidden');
      this._countdownHideTimer = setTimeout(() => cd.classList.add('hidden'), 650);
    } else {
      cd.classList.add('hidden');
    }
  }

  _onRaceFinish(standings, extra = null) {
    const myEntry = standings.find((s) => s.isLocal);
    const trafficScore = this.race.trafficSys ? this.race.trafficSys.score : 0;
    const recs = recordRaceResult(this.profile, {
      trackId: this.race.track.id,
      laps: this.race.totalLaps,
      mode: this.race.mode,
      rank: myEntry?.rank || 1,
      finishTimeMs: myEntry?.finishTimeMs || this.race.raceTimeMs,
      bestLapMs: myEntry?.bestLapMs || 0,
      trafficScore,
      careerEvent: this.race.careerEvent
    });
    if (extra?.recordedGhost && recs.newBestLap) {
      saveGhost(this.race.track.id, extra.recordedGhost);
    }
    saveProfile(this.profile);
    this.audio.playRewardChime?.();

    if (this.race.mode === 'traffic') {
      $('results-title').textContent = `پایان ترافیک — امتیاز ${trafficScore}`;
    } else if (this.race.mode === 'career') {
      const stars = recs.starsEarned || 0;
      $('results-title').textContent = `پایان رویداد — ${'★'.repeat(stars)}${'☆'.repeat(Math.max(0, 3 - stars))}`;
    } else {
      $('results-title').textContent = myEntry?.rank === 1 ? '🏆 قهرمانی!' : `پایان مسابقه — رتبه ${myEntry?.rank}`;
    }
    $('results-reward-badge').textContent = recs.coinsEarned > 0 ? `+${recs.coinsEarned} سکه` : '';
    $('results-record-badge').textContent = recs.newBestRace ? '★ رکورد جدید مسابقه!' : (recs.newBestLap ? '★ رکورد جدید دور!' : '');
    $('btn-res-replay').textContent = this.race.mode === 'multiplayer' ? 'درخواست بازی مجدد' : 'مسابقه دوباره';
    $('results-tbody').innerHTML = standings.map((s) => `
      <tr class="${s.isLocal ? 'me' : ''}">
        <td>${s.rank}</td>
        <td>${s.name}</td>
        <td>${s.carName}</td>
        <td>${this.race.mode === 'traffic' ? `${trafficScore} امتیاز` : (s.finished ? fmtMs(s.finishTimeMs) : `دور ${s.lap}`)}</td>
        <td>${fmtMs(s.bestLapMs)}</td>
      </tr>
    `).join('');
    $('results-modal').classList.remove('hidden');
  }

  _setHudText(id, val) {
    if (this._hudCache[id] === val) return;
    this._hudCache[id] = val;
    const el = $(id);
    if (el) el.textContent = val;
  }

  _setHudWidth(id, pctStr) {
    const key = `w:${id}`;
    if (this._hudCache[key] === pctStr) return;
    this._hudCache[key] = pctStr;
    const el = $(id);
    if (el) el.style.width = pctStr;
  }

  _updateHud(snap) {
    const isTraffic = snap.mode === 'traffic';
    this._setHudText('hud-rank-lbl', isTraffic ? 'امتیاز' : 'رتبه');
    this._setHudText('hud-rank', isTraffic ? String(snap.trafficScore || 0) : `${snap.rank}/${snap.totalCars}`);
    this._setHudText('hud-lap-lbl', isTraffic ? 'کمبو' : 'دور');
    this._setHudText('hud-lap', isTraffic ? `×${Math.max(1, snap.trafficCombo || 1)}` : (snap.totalLaps > 0 ? `${snap.lap}/${snap.totalLaps}` : 'آزاد'));
    this._setHudText('hud-time', fmtMs(snap.raceTimeMs));
    this._setHudText('hud-best-lbl', isTraffic ? 'رکورد' : 'بهترین دور');
    this._setHudText('hud-best', isTraffic ? String(this.profile.bestTrafficScore || 0) : fmtMs(snap.bestLapMs));
    this._setHudText('hud-fps', String(snap.fps || 60));
    this._setHudText('hud-speed', String(snap.speedKmh));
    this._setHudText('hud-gear', snap.gear);

    if (isTraffic) {
      this._setHudText('traffic-combo-txt', snap.trafficCombo > 0 ? `کمبو ×${snap.trafficCombo}` : 'آماده سبقت');
      this._setHudText('traffic-event-txt', snap.trafficEvent || '');
    }

    const streaks = $('speed-streaks');
    if (streaks) {
      const op = snap.speedKmh > 135 ? Math.min(0.85, (snap.speedKmh - 135) / 145 + (snap.nitroActive ? 0.25 : 0)) : 0;
      const opStr = op.toFixed(2);
      if (this._hudCache._streak !== opStr) {
        this._hudCache._streak = opStr;
        streaks.style.opacity = opStr;
      }
    }

    const rpmPct = Math.round(Math.max(4, Math.min(100, (snap.rpm / Math.max(1000, snap.redlineRpm)) * 100)));
    this._setHudWidth('hud-rpm-fill', `${rpmPct}%`);
    this._setHudWidth('hud-nitro-fill', `${snap.nitro}%`);
    this._setHudWidth('hud-fuel-fill', `${snap.fuel}%`);
    this._setHudWidth('hud-dmg-fill', `${snap.damage}%`);
    this._setHudText('hud-energy-lbl', snap.isEv ? 'باتری' : 'سوخت');
    this._setHudText('hud-boost-wrap', snap.maxBoostBar > 0 ? `${snap.boostBar.toFixed(1)} BAR` : (snap.isEv ? 'EV 800V' : ''));

    if (snap.phase === 'countdown') {
      this._setHudText('countdown-banner', snap.countdown > 0.2 ? String(Math.ceil(snap.countdown)) : 'شروع!');
    }
    const ww = !!snap.wrongWay;
    if (this._hudCache._ww !== ww) {
      this._hudCache._ww = ww;
      $('wrong-way-banner').classList.toggle('hidden', !ww);
    }
    this._drawMinimap(snap.positions);
  }

  _buildMinimapBase(track, w, h) {
    const off = document.createElement('canvas');
    off.width = w;
    off.height = h;
    const ctx = off.getContext('2d');
    const b = track.bounds;
    const pad = 12;
    const spanX = Math.max(1, b.maxX - b.minX);
    const spanZ = Math.max(1, b.maxZ - b.minZ);
    const scale = Math.min((w - pad * 2) / spanX, (h - pad * 2) / spanZ);
    const ox = (w - spanX * scale) * 0.5 - b.minX * scale;
    const oz = (h - spanZ * scale) * 0.5 - b.minZ * scale;

    ctx.strokeStyle = 'rgba(148, 163, 184, 0.78)';
    ctx.lineWidth = 4;
    ctx.beginPath();
    for (let i = 0; i <= track.numSamples; i += 2) {
      const s = track.samples[i % track.numSamples];
      const px = s.x * scale + ox;
      const py = s.z * scale + oz;
      if (i === 0) ctx.moveTo(px, py);
      else ctx.lineTo(px, py);
    }
    ctx.closePath();
    ctx.stroke();

    const s0 = track.samples[0];
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(s0.x * scale + ox - 3, s0.z * scale + oz - 3, 6, 6);

    this._minimapCache = { trackId: track.id, canvas: off, w, h, scale, ox, oz };
  }

  _drawMinimap(positions) {
    const c = $('minimap-canvas');
    if (!c || !this.race.track) return;
    const tr = this.race.track;
    const w = c.width;
    const h = c.height;
    if (this._minimapCache.trackId !== tr.id || this._minimapCache.w !== w || this._minimapCache.h !== h) {
      this._buildMinimapBase(tr, w, h);
    }
    if (!this._minimapCtx || this._minimapCtxCanvas !== c) {
      this._minimapCtxCanvas = c;
      this._minimapCtx = c.getContext('2d');
    }
    const ctx = this._minimapCtx;
    const mc = this._minimapCache;
    ctx.clearRect(0, 0, w, h);
    ctx.drawImage(mc.canvas, 0, 0);

    for (let i = 0; i < positions.length; i++) {
      const p = positions[i];
      ctx.beginPath();
      ctx.fillStyle = p.isLocal ? '#f59e0b' : (p.color || '#38bdf8');
      ctx.arc(p.x * mc.scale + mc.ox, p.z * mc.scale + mc.oz, p.isLocal ? 4.5 : 3.2, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  _loop(nowMs) {
    if (this._cleanedUp) return;
    if (document.hidden) {
      this.lastFrameMs = nowMs;
      requestAnimationFrame((t) => this._loop(t));
      return;
    }
    const dtSec = Math.min(0.05, Math.max(0.001, (nowMs - this.lastFrameMs) / 1000));
    this.lastFrameMs = nowMs;

    try {
      if (this.activeView === 'race') {
        this.race.step(dtSec, nowMs);
      } else {
        const modalOpen =
          !$('setup-modal')?.classList.contains('hidden') ||
          !$('lobby-modal')?.classList.contains('hidden') ||
          !$('settings-modal')?.classList.contains('hidden');
        if (!modalOpen || !this._lastGarageDrawAt || nowMs - this._lastGarageDrawAt >= 80) {
          this._lastGarageDrawAt = nowMs;
          this.garage.render(dtSec);
        }
      }
    } catch (err) {
      if (!this._loggedLoopErr) {
        this._loggedLoopErr = true;
        window.PeykGame?.log?.('ERROR', `Render loop error: ${err?.message || err}`);
        showToast('خطای موقت در رندر گرافیکی');
      }
    }

    requestAnimationFrame((t) => this._loop(t));
  }
}

function showFatalStartupError(err) {
  const msg = String(err?.message || err || 'خطای ناشناخته');
  try { window.PeykGame?.log?.('ERROR', `Fatal startup error: ${msg}`); } catch { /* noop */ }
  const existing = document.getElementById('fatal-error-overlay');
  if (existing) existing.remove();
  const overlay = document.createElement('div');
  overlay.id = 'fatal-error-overlay';
  overlay.className = 'fatal-error-overlay';
  overlay.innerHTML = `
    <div style="font-size:20px;font-weight:900;color:#f59e0b;">امکان راه‌اندازی موتور گرافیکی بازی وجود ندارد</div>
    <div style="font-size:13px;color:#cbd5e1;max-width:460px;line-height:1.7;">${msg}</div>
    <button id="btn-fatal-reload" class="btn btn-primary" style="margin-top:8px;">تلاش مجدد</button>
  `;
  document.body.appendChild(overlay);
  const btn = document.getElementById('btn-fatal-reload');
  if (btn) btn.onclick = () => location.reload();
}

function bootPeykRacing() {
  try {
    new PeykRacingApp();
  } catch (err) {
    showFatalStartupError(err);
  }
}

if (document.readyState === 'loading') {
  window.addEventListener('DOMContentLoaded', bootPeykRacing);
} else {
  bootPeykRacing();
}
