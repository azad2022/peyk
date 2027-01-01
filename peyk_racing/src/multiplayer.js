/**
 * PEYK RACING — Peyk Game Engine V2 Multiplayer Controller (Wi-Fi Direct, Host-Authoritative)
 *
 * Strictly obeys Peyk Game Engine V2 limits:
 *  - sendActionFast payload < 4 KB (sent at ~16 Hz)
 *  - sendStatePatch payload < 32 KB (sent at ~18 Hz)
 *  - broadcastState full snapshot < 64 KB (sent at ~1 Hz)
 *  - Total host broadcast rate < 25 Hz
 *  - Minimum 2 real players to start a multiplayer race (NO fake AI players)
 *  - Handles INIT, PLAYER_JOINED, PLAYER_LEFT, PLAYER_DISCONNECTED, PLAYER_RECONNECTED,
 *    ACTION, ACTION_ACK, STATE, STATE_PATCH, PING_UPDATE, GAME_END
 */

import { GAME_VERSION } from './data.js';

const MAX_FAST_BYTES = 3900;
const MAX_PATCH_BYTES = 31000;

function byteLen(obj) {
  try {
    return new TextEncoder().encode(JSON.stringify(obj)).length;
  } catch {
    return JSON.stringify(obj).length * 2;
  }
}

function safeParse(val) {
  if (typeof val !== 'string') return val;
  try { return JSON.parse(val); } catch { return null; }
}

export function round2(n) { return Math.round((n || 0) * 100) / 100; }
export function round3(n) { return Math.round((n || 0) * 1000) / 1000; }

/**
 * Compact vehicle telemetry serializer for STATE / STATE_PATCH (< 280 bytes/car).
 */
export function serializeCarSnapshot(v) {
  return {
    id: v.id,
    x: round2(v.x),
    y: round2(v.y),
    z: round2(v.z),
    vx: round2(v.vx),
    vz: round2(v.vz),
    yw: round3(v.yaw),
    av: round2(v.angularVelY),
    p: round3(v.pitch),
    rl: round3(v.roll),
    st: round3(v.steerAngle),
    sp: round2(v.speedMs),
    rm: Math.round(v.engineState.rpm),
    gr: v.engineState.gear,
    nt: Math.round(v.nitro),
    na: v.nitroActive ? 1 : 0,
    br: v.isBraking ? 1 : 0,
    lt: v.lightsOn ? 1 : 0,
    dm: Math.round(v.damage),
    sk: round2(v.skidIntensity),
    dr: Math.round(v.driftAngleDeg),
    lp: v.lap,
    pr: round3(v.totalProgress),
    fn: v.finished ? 1 : 0,
    ft: Math.round(v.finishTimeMs || 0),
    bl: Math.round(v.bestLapMs || 0),
    gh: v.isGhost ? 1 : 0
  };
}

/**
 * Builds a compact ACTION_FAST input payload (strictly < 4 KB, typically ~90 bytes).
 */
export function buildInputActionPayload(input, lightsOn, seq) {
  return {
    t: 'in',
    sq: seq,
    th: round2(input.throttle),
    br: round2(input.brake),
    st: round2(input.steer),
    hb: round2(input.handbrake),
    nt: input.nitro ? 1 : 0,
    lt: lightsOn ? 1 : 0,
    su: input.shiftUp ? 1 : 0,
    sd: input.shiftDown ? 1 : 0
  };
}

/**
 * Builds a compact diff STATE_PATCH from previous snapshot.
 */
export function buildStatePatchPayload(currCars, prevMap, raceMeta) {
  const cars = [];
  for (let i = 0; i < currCars.length; i++) {
    const snap = serializeCarSnapshot(currCars[i]);
    const prev = prevMap.get(snap.id);
    if (!prev ||
        Math.abs(snap.x - prev.x) > 0.04 ||
        Math.abs(snap.z - prev.z) > 0.04 ||
        Math.abs(snap.yw - prev.yw) > 0.015 ||
        snap.gr !== prev.gr ||
        snap.lp !== prev.lp ||
        snap.fn !== prev.fn ||
        snap.br !== prev.br ||
        snap.na !== prev.na ||
        snap.gh !== prev.gh) {
      cars.push(snap);
    }
  }
  return {
    t: 'sp',
    ph: raceMeta.phase,
    ct: Math.round(raceMeta.raceTimeMs),
    cd: round2(raceMeta.countdown),
    cars
  };
}

export class MultiplayerManager {
  constructor(callbacks) {
    this.cb = callbacks || {};
    this.available = false;
    this.isHost = false;
    this.localPlayerId = 'local';
    this.localPlayerName = 'بازیکن';
    this.sessionMode = 'local';
    this.players = new Map(); // id -> { id, name, isHost, connected, pingMs, carId, engineId, paintId, rimId, ready }
    this.remoteInputs = new Map(); // id -> latest input object
    this.disconnectedIds = new Set();
    this.mismatchedPeers = new Map(); // id -> remoteVersion
    this.lobbyConfig = { trackId: 'mountain', laps: 2, weatherId: 'sunny', worldSeed: 202607 };
    this.seq = 0;
    this.lastSendInputAt = 0;
    this.lastPatchAt = 0;
    this.lastFullStateAt = 0;
    this.prevCarSnapMap = new Map();
    this.lastRemoteState = null;
    this._bound = false;
  }

  init() {
    const sdk = typeof window !== 'undefined' ? window.PeykGame : null;
    if (!sdk) {
      this.available = false;
      return false;
    }
    this.available = true;
    if (this._bound) return true;
    this._bound = true;

    try {
      sdk.display?.setKeepScreenOn?.(true);
      sdk.display?.setOrientation?.('landscape');
      sdk.display?.setFullscreen?.(true);
    } catch { /* noop */ }

    const dispatch = (ev) => {
      if (!ev || !ev.type) return;
      switch (ev.type) {
        case 'INIT': this._onInit(ev.context || ev); break;
        case 'PLAYER_JOINED': this._onPlayerJoined(ev); break;
        case 'PLAYER_LEFT': this._onPlayerLeft(ev); break;
        case 'PLAYER_DISCONNECTED': this._onPlayerDisconnected(ev); break;
        case 'PLAYER_RECONNECTED': this._onPlayerReconnected(ev); break;
        case 'ACTION': this._onAction(ev); break;
        case 'ACTION_ACK': this.cb.onActionAck?.(ev); break;
        case 'STATE': this._onState(ev); break;
        case 'STATE_PATCH': this._onStatePatch(ev); break;
        case 'PING_UPDATE': this._onPingUpdate(ev); break;
        case 'GAME_END': this.cb.onGameEnd?.(ev); break;
      }
    };

    if (typeof sdk.onEvent === 'function') {
      sdk.onEvent(dispatch);
    }

    // Hydrate immediately if context already populated before script loaded
    try {
      const ctx = typeof sdk.getContext === 'function' ? sdk.getContext() : null;
      if (ctx && (ctx.myPeerId || ctx.mode)) {
        this._onInit(ctx);
      }
    } catch { /* noop */ }

    return true;
  }

  isMultiplayerActive() {
    return this.available && this.sessionMode !== 'local' && this.sessionMode !== 'solo' && this.sessionMode !== 'offline';
  }

  _onInit(ctx) {
    if (!ctx) return;
    this.localPlayerId = ctx.myPeerId || ctx.playerId || ctx.selfId || 'local';
    this.localPlayerName = ctx.myName || ctx.playerName || ctx.selfName || 'راننده';
    this.isHost = !!ctx.isHost;
    const isMp = ctx.isLocalOnly === false ||
      ctx.isMultiplayer === true ||
      (typeof ctx.mode === 'string' && ctx.mode !== 'local' && ctx.mode !== 'solo' && ctx.mode !== 'offline');
    this.sessionMode = ctx.mode || (isMp ? 'multiplayer' : 'local');

    if (Array.isArray(ctx.players)) {
      this.players.clear();
      ctx.players.forEach((p) => {
        const id = p.peerId || p.id || p.playerId;
        if (!id) return;
        this.players.set(id, {
          id,
          name: p.name || p.displayName || 'راننده',
          isHost: !!p.isHost,
          connected: p.isDisconnected ? false : (p.connected !== false),
          pingMs: ctx.rttMs || p.pingMs || 0,
          carId: p.carId || 'rally_awd',
          engineId: p.engineId || 'i4_turbo',
          paintId: p.paintId || 'amber',
          rimId: p.rimId || 'rally_dish',
          ready: !!(p.isReady || p.ready)
        });
      });
    }

    if (this.isMultiplayerActive() && !this.players.has(this.localPlayerId)) {
      this.players.set(this.localPlayerId, {
        id: this.localPlayerId,
        name: this.localPlayerName,
        isHost: this.isHost,
        connected: true,
        pingMs: ctx.rttMs || 0,
        carId: 'rally_awd',
        engineId: 'i4_turbo',
        paintId: 'amber',
        rimId: 'rally_dish',
        ready: this.isHost
      });
    }

    this.cb.onInit?.({
      isMultiplayer: this.isMultiplayerActive(),
      isHost: this.isHost,
      localPlayerId: this.localPlayerId,
      players: this.getPlayersList(),
      lobbyConfig: this.lobbyConfig
    });
  }

  _onPlayerJoined(ev) {
    const p = ev?.player || ev;
    const id = p?.peerId || p?.id || p?.playerId;
    if (!id) return;
    this.players.set(id, {
      id,
      name: p.name || p.displayName || 'راننده',
      isHost: !!p.isHost,
      connected: true,
      pingMs: p.pingMs || 0,
      carId: p.carId || 'gt_coupe',
      engineId: p.engineId || 'v6_na',
      paintId: p.paintId || 'cobalt',
      rimId: p.rimId || 'twin_y',
      ready: !!(p.isReady || p.ready)
    });
    this.disconnectedIds.delete(id);
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
    if (this.isHost) this.broadcastLobbyState();
  }

  _onPlayerLeft(ev) {
    const id = ev?.peerId || ev?.playerId || ev?.id;
    if (!id) return;
    this.players.delete(id);
    this.remoteInputs.delete(id);
    this.disconnectedIds.delete(id);
    this.cb.onPlayerLeft?.(id);
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
  }

  _onPlayerDisconnected(ev) {
    const id = ev?.peerId || ev?.playerId || ev?.id;
    if (!id) return;
    const p = this.players.get(id);
    if (p) p.connected = false;
    this.disconnectedIds.add(id);
    this.cb.onPlayerDisconnected?.(id);
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
  }

  _onPlayerReconnected(ev) {
    const id = ev?.peerId || ev?.playerId || ev?.id;
    if (!id) return;
    const p = this.players.get(id);
    if (p) p.connected = true;
    this.disconnectedIds.delete(id);
    this.cb.onPlayerReconnected?.(id);
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
  }

  _onAction(ev) {
    const fromId = ev?.fromPeerId || ev?.senderPeerId || ev?.peerId || ev?.playerId;
    const rawPayload = ev?.payload ?? ev?.payloadJson ?? ev?.action ?? ev;
    const payload = safeParse(rawPayload);
    if (!payload) return;

    if (payload.t === 'in' && fromId) {
      this.remoteInputs.set(fromId, {
        throttle: Number(payload.th) || 0,
        brake: Number(payload.br) || 0,
        steer: Number(payload.st) || 0,
        handbrake: Number(payload.hb) || 0,
        nitro: payload.nt ? 1 : 0,
        lightsOn: !!payload.lt,
        shiftUp: !!payload.su,
        shiftDown: !!payload.sd
      });
    } else if (payload.t === 'lobby_sel' && fromId) {
      if (payload.ver && payload.ver !== GAME_VERSION) {
        this.mismatchedPeers.set(fromId, String(payload.ver));
        this.cb.onVersionMismatch?.(`نسخه بازی بازیکن (${payload.ver}) با نسخه شما (${GAME_VERSION}) مطابقت ندارد`);
      } else {
        this.mismatchedPeers.delete(fromId);
      }
      const p = this.players.get(fromId);
      if (p) {
        if (payload.carId) p.carId = payload.carId;
        if (payload.engineId) p.engineId = payload.engineId;
        if (payload.paintId) p.paintId = payload.paintId;
        if (payload.rimId) p.rimId = payload.rimId;
        if (payload.ver) p.ver = payload.ver;
        if (typeof payload.ready === 'boolean') p.ready = payload.ready;
        this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
        if (this.isHost) this.broadcastLobbyState();
      }
    } else if (payload.t === 'rematch_req') {
      this.cb.onRematch?.();
    }
  }

  _onState(ev) {
    const rawState = ev?.state ?? ev?.stateJson ?? ev;
    const state = safeParse(rawState);
    if (!state) return;
    if (state.t === 'lobby') {
      if (state.ver && state.ver !== GAME_VERSION) {
        this.cb.onVersionMismatch?.(`نسخه بازی میزبان (${state.ver}) با نسخه شما (${GAME_VERSION}) همخوانی ندارد. لطفاً بازی را به‌روزرسانی کنید.`);
      }
      if (state.cfg) this.lobbyConfig = { ...this.lobbyConfig, ...state.cfg };
      if (Array.isArray(state.players)) {
        state.players.forEach((rp) => {
          const existing = this.players.get(rp.id) || {};
          this.players.set(rp.id, { ...existing, ...rp });
        });
      }
      this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
      return;
    }
    if (state.t === 'start_race') {
      if (state.ver && state.ver !== GAME_VERSION) {
        this.cb.onVersionMismatch?.(`امکان شروع نیست: نسخه میزبان (${state.ver}) با نسخه شما (${GAME_VERSION}) متفاوت است.`);
        return;
      }
      this.prevCarSnapMap.clear();
      this.cb.onStartRace?.(state);
      return;
    }
    if (state.t === 'rematch') {
      this.prevCarSnapMap.clear();
      this.cb.onRematch?.();
      return;
    }
    if (state.t === 'sf' || Array.isArray(state.cars)) {
      this.lastRemoteState = state;
      this.cb.onRemoteState?.(state, false);
    }
  }

  _onStatePatch(ev) {
    const rawPatch = ev?.patch ?? ev?.patchJson ?? ev?.state ?? ev;
    const patch = safeParse(rawPatch);
    if (!patch || !Array.isArray(patch.cars)) return;
    this.cb.onRemoteState?.(patch, true);
  }

  _onPingUpdate(ev) {
    if (!ev) return;
    if (typeof ev.rttMs === 'number') {
      const me = this.players.get(this.localPlayerId);
      if (me) me.pingMs = Math.round(ev.rttMs);
    }
    if (ev.pings && typeof ev.pings === 'object') {
      Object.entries(ev.pings).forEach(([id, ms]) => {
        const p = this.players.get(id);
        if (p) p.pingMs = Math.round(Number(ms) || 0);
      });
    }
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
  }

  getPlayersList() {
    return Array.from(this.players.values()).slice(0, 4);
  }

  canHostStartRace() {
    const list = this.getPlayersList().filter((p) => p.connected);
    if (list.length < 2) return { ok: false, reason: 'برای شروع حداقل ۲ بازیکن واقعی لازم است' };
    if (this.mismatchedPeers.size > 0) {
      return { ok: false, reason: 'نسخه بازی یکی از بازیکنان متفاوت است — همه باید نسخه ۱.۲.۰ داشته باشند' };
    }
    const notReady = list.find((p) => !p.isHost && !p.ready);
    if (notReady) return { ok: false, reason: `${notReady.name} هنوز آماده نیست` };
    return { ok: true, reason: '' };
  }

  sendLobbySelection(sel) {
    const self = this.players.get(this.localPlayerId);
    if (self) Object.assign(self, { ...sel, ver: GAME_VERSION });
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
    if (!this.isMultiplayerActive()) return;
    if (typeof sel.ready === 'boolean') {
      try { window.PeykGame.setReady?.(sel.ready); } catch { /* noop */ }
    }
    if (this.isHost) {
      this.broadcastLobbyState();
    } else {
      try {
        window.PeykGame.sendActionReliable?.({ t: 'lobby_sel', ver: GAME_VERSION, ...sel });
      } catch { /* noop */ }
    }
  }

  setHostLobbyConfig(cfg) {
    if (!this.isHost) return;
    this.lobbyConfig = { ...this.lobbyConfig, ...cfg };
    this.cb.onLobbyUpdate?.(this.getPlayersList(), this.lobbyConfig);
    this.broadcastLobbyState();
  }

  broadcastLobbyState() {
    if (!this.isHost || !this.isMultiplayerActive()) return;
    const payload = { t: 'lobby', ver: GAME_VERSION, cfg: this.lobbyConfig, players: this.getPlayersList() };
    try { window.PeykGame.broadcastState?.(payload); } catch { /* noop */ }
  }

  broadcastStartRace() {
    if (!this.isHost || !this.isMultiplayerActive()) return false;
    const check = this.canHostStartRace();
    if (!check.ok) return false;
    const roster = this.getPlayersList().filter((p) => p.connected);
    const seed = ((Date.now() ^ 0x5f3759df) >>> 0);
    this.lobbyConfig.worldSeed = seed;
    const payload = {
      t: 'start_race',
      ver: GAME_VERSION,
      worldSeed: seed,
      cfg: this.lobbyConfig,
      players: roster,
      startedAt: Date.now()
    };
    this.prevCarSnapMap.clear();
    try { window.PeykGame.broadcastState?.(payload); } catch { /* noop */ }
    this.cb.onStartRace?.(payload);
    return true;
  }

  requestRematch() {
    if (!this.isMultiplayerActive()) return;
    if (this.isHost) {
      this.players.forEach((p) => { if (!p.isHost) p.ready = false; });
      this.prevCarSnapMap.clear();
      try { window.PeykGame.broadcastState?.({ t: 'rematch', ver: GAME_VERSION }); } catch { /* noop */ }
      this.cb.onRematch?.();
      this.broadcastLobbyState();
    } else {
      try { window.PeykGame.sendActionReliable?.({ t: 'rematch_req', ver: GAME_VERSION }); } catch { /* noop */ }
    }
  }

  sendLocalInput(input, lightsOn, nowMs) {
    if (!this.isMultiplayerActive() || this.isHost) return;
    // Cap at 16 Hz (62ms)
    if (nowMs - this.lastSendInputAt < 62) return;
    this.lastSendInputAt = nowMs;
    const payload = buildInputActionPayload(input, lightsOn, ++this.seq);
    if (byteLen(payload) >= MAX_FAST_BYTES) return;
    try {
      if (typeof window.PeykGame.sendActionFast === 'function') {
        window.PeykGame.sendActionFast(payload);
      } else {
        window.PeykGame.sendAction?.(payload);
      }
    } catch { /* noop */ }
  }

  broadcastRaceTick(vehicles, raceMeta, nowMs) {
    if (!this.isMultiplayerActive() || !this.isHost) return;

    // Full snapshot at ~1 Hz for late reconciliation
    if (nowMs - this.lastFullStateAt >= 1000) {
      this.lastFullStateAt = nowMs;
      this.lastPatchAt = nowMs;
      const cars = vehicles.map((v) => {
        const s = serializeCarSnapshot(v);
        this.prevCarSnapMap.set(s.id, s);
        return s;
      });
      const full = { t: 'sf', ph: raceMeta.phase, ct: Math.round(raceMeta.raceTimeMs), cd: round2(raceMeta.countdown), cars };
      try { window.PeykGame.broadcastState?.(full); } catch { /* noop */ }
      return;
    }

    // Diff patch at ~18 Hz (55ms) — combined host rate <= 19 Hz (< 25 Hz limit)
    if (nowMs - this.lastPatchAt < 55) return;
    this.lastPatchAt = nowMs;
    const patch = buildStatePatchPayload(vehicles, this.prevCarSnapMap, raceMeta);
    if (patch.cars.length === 0 && raceMeta.phase !== 'countdown') return;
    if (byteLen(patch) >= MAX_PATCH_BYTES) return;
    patch.cars.forEach((s) => this.prevCarSnapMap.set(s.id, s));
    try {
      if (typeof window.PeykGame.sendStatePatch === 'function') {
        window.PeykGame.sendStatePatch(patch);
      } else {
        window.PeykGame.broadcastState?.(patch);
      }
    } catch { /* noop */ }
  }

  finishGame(winnerPeerId = '', summaryText = '', scoresObj = {}) {
    if (!this.available) return;
    try {
      window.PeykGame.finishGame?.(winnerPeerId, summaryText, scoresObj);
    } catch { /* noop */ }
  }
}
