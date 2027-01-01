/**
 * PEYK RACING — Persistent Storage Wrapper (v2 with v1 Migration)
 * Exclusively uses PeykGame.storage (never relies on localStorage),
 * with safe in-memory fallback for standalone browser/Node testing.
 * Migrates v1 saves without wiping stats, records, or selected vehicle.
 */

import { CAR_COSTS, ENGINE_COSTS, PAINTS, RIMS } from './data.js';

const LEGACY_KEY_V1 = 'peyk_racing_profile_v1';
const STORAGE_KEY_V2 = 'peyk_racing_profile_v2';
const GHOST_KEY_PREFIX = 'peyk_racing_ghost_';

const FREE_CARS = Object.keys(CAR_COSTS).filter((k) => CAR_COSTS[k] === 0);
const FREE_ENGINES = Object.keys(ENGINE_COSTS).filter((k) => ENGINE_COSTS[k] === 0);
const FREE_PAINTS = PAINTS.filter((p) => (p.cost || 0) === 0).map((p) => p.id);
const FREE_RIMS = RIMS.filter((r) => (r.cost || 0) === 0).map((r) => r.id);

export const DEFAULT_PROFILE = {
  schemaVersion: 2,
  carId: 'rally_awd',
  engineId: 'i4_turbo',
  paintId: 'amber',
  rimId: 'rally_dish',
  trackId: 'mountain',
  weatherId: 'sunny',
  laps: 2,
  difficulty: 'medium',
  transmissionMode: 'auto',
  controlMode: 'buttons', // 'buttons' | 'slider'
  steeringSensitivity: 1.0,
  autoGas: false,
  brakeAssist: false,
  steerAssist: false,
  tiltEnabled: false,
  quality: 'medium', // 'low' | 'medium' | 'high'
  volume: 0.62,
  engineVolume: 0.72,
  sfxVolume: 0.78,
  hapticsEnabled: true,
  cameraMode: 0, // 0 chase, 1 hood, 2 cockpit
  tutorialDone: false,
  completedRaces: 0,
  wins: 0,
  totalPoints: 0,
  coins: 600,
  bestTrafficScore: 0,
  careerStars: {}, // { [eventId]: 1..3 }
  unlockedCars: [...FREE_CARS],
  unlockedEngines: [...FREE_ENGINES],
  unlockedPaints: [...FREE_PAINTS],
  unlockedRims: [...FREE_RIMS],
  bestLaps: {}, // { [trackId]: ms }
  bestRaces: {}, // { [trackId_laps]: ms }
  sectorBests: {} // { [trackId]: [ms, ms, ms] }
};

const memFallback = new Map();

function hasPeykStorage() {
  return typeof window !== 'undefined' && window.PeykGame && window.PeykGame.storage;
}

function withTimeout(promise, ms) {
  return Promise.race([
    promise,
    new Promise((_, reject) => setTimeout(() => reject(new Error('storage timeout')), ms))
  ]);
}

async function rawGet(key) {
  if (hasPeykStorage()) {
    return withTimeout(window.PeykGame.storage.get(key), 1500);
  }
  return memFallback.get(key) || null;
}

async function rawSet(key, value) {
  const serialized = typeof value === 'string' ? value : JSON.stringify(value);
  if (serialized.length > 60000) return false; // Stay under 64 KB PeykGame limit
  if (hasPeykStorage()) {
    await window.PeykGame.storage.set(key, value);
  } else {
    memFallback.set(key, serialized);
  }
  return true;
}

function uniqMerge(a, b) {
  return Array.from(new Set([...(Array.isArray(a) ? a : []), ...(Array.isArray(b) ? b : [])]));
}

function cloneDefault() {
  return {
    ...DEFAULT_PROFILE,
    unlockedCars: [...FREE_CARS],
    unlockedEngines: [...FREE_ENGINES],
    unlockedPaints: [...FREE_PAINTS],
    unlockedRims: [...FREE_RIMS],
    careerStars: {},
    bestLaps: {},
    bestRaces: {},
    sectorBests: {}
  };
}

function hydrateProfile(parsed, migratedFromV1 = false) {
  const base = cloneDefault();
  if (!parsed || typeof parsed !== 'object') return base;
  const out = {
    ...base,
    ...parsed,
    schemaVersion: 2,
    careerStars: parsed.careerStars && typeof parsed.careerStars === 'object' ? { ...parsed.careerStars } : {},
    bestLaps: parsed.bestLaps && typeof parsed.bestLaps === 'object' ? { ...parsed.bestLaps } : {},
    bestRaces: parsed.bestRaces && typeof parsed.bestRaces === 'object' ? { ...parsed.bestRaces } : {},
    sectorBests: parsed.sectorBests && typeof parsed.sectorBests === 'object' ? { ...parsed.sectorBests } : {},
    unlockedCars: uniqMerge(FREE_CARS, parsed.unlockedCars),
    unlockedEngines: uniqMerge(FREE_ENGINES, parsed.unlockedEngines),
    unlockedPaints: uniqMerge(FREE_PAINTS, parsed.unlockedPaints),
    unlockedRims: uniqMerge(FREE_RIMS, parsed.unlockedRims)
  };
  // Preserve whatever car/engine/paint/rim a v1 user already had equipped
  if (out.carId && !out.unlockedCars.includes(out.carId)) out.unlockedCars.push(out.carId);
  if (out.engineId && !out.unlockedEngines.includes(out.engineId)) out.unlockedEngines.push(out.engineId);
  if (out.paintId && !out.unlockedPaints.includes(out.paintId)) out.unlockedPaints.push(out.paintId);
  if (out.rimId && !out.unlockedRims.includes(out.rimId)) out.unlockedRims.push(out.rimId);
  // Migrate legacy single volume slider to engine/sfx if missing
  if (typeof parsed.volume === 'number' && typeof parsed.engineVolume !== 'number') {
    out.engineVolume = Math.max(0, Math.min(1, parsed.volume));
    out.sfxVolume = Math.max(0, Math.min(1, parsed.volume));
  }
  if (migratedFromV1) {
    // Award retroactive coins from v1 race points so upgrading feels rewarding
    const legacyCoins = Math.round((out.totalPoints || 0) * 1.6);
    out.coins = Math.max(base.coins, (parsed.coins || 0) + legacyCoins);
  }
  return out;
}

export async function loadProfile() {
  try {
    let raw = await rawGet(STORAGE_KEY_V2);
    if (raw) {
      const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw;
      return hydrateProfile(parsed, false);
    }
    // Check legacy v1 key and migrate seamlessly
    const legacyRaw = await rawGet(LEGACY_KEY_V1);
    if (legacyRaw) {
      const legacyParsed = typeof legacyRaw === 'string' ? JSON.parse(legacyRaw) : legacyRaw;
      const migrated = hydrateProfile(legacyParsed, true);
      await saveProfile(migrated);
      return migrated;
    }
    return cloneDefault();
  } catch {
    return cloneDefault();
  }
}

export async function saveProfile(profile) {
  try {
    profile.schemaVersion = 2;
    return await rawSet(STORAGE_KEY_V2, profile);
  } catch {
    return false;
  }
}

export async function loadGhost(trackId) {
  try {
    const raw = await rawGet(`${GHOST_KEY_PREFIX}${trackId}`);
    if (!raw) return null;
    const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw;
    if (!parsed || !Array.isArray(parsed.frames) || parsed.frames.length < 10) return null;
    return parsed;
  } catch {
    return null;
  }
}

export async function saveGhost(trackId, ghostData) {
  try {
    if (!ghostData || !Array.isArray(ghostData.frames)) return false;
    // Cap frames to stay well under 64 KB (each frame ~24 bytes -> 1200 frames ~29 KB)
    const maxFrames = 1200;
    const trimmed = ghostData.frames.length > maxFrames
      ? ghostData.frames.filter((_, i) => i % Math.ceil(ghostData.frames.length / maxFrames) === 0)
      : ghostData.frames;
    return await rawSet(`${GHOST_KEY_PREFIX}${trackId}`, {
      lapMs: Math.round(ghostData.lapMs || 0),
      carId: ghostData.carId || 'rally_awd',
      frames: trimmed
    });
  } catch {
    return false;
  }
}

export function isItemUnlocked(profile, kind, id) {
  if (kind === 'car') return (CAR_COSTS[id] || 0) === 0 || (profile.unlockedCars || []).includes(id);
  if (kind === 'engine') return (ENGINE_COSTS[id] || 0) === 0 || (profile.unlockedEngines || []).includes(id);
  if (kind === 'paint') {
    const p = PAINTS.find((x) => x.id === id);
    return !p || (p.cost || 0) === 0 || (profile.unlockedPaints || []).includes(id);
  }
  if (kind === 'rim') {
    const r = RIMS.find((x) => x.id === id);
    return !r || (r.cost || 0) === 0 || (profile.unlockedRims || []).includes(id);
  }
  return true;
}

export function tryUnlockItem(profile, kind, id, cost) {
  if (isItemUnlocked(profile, kind, id)) return { ok: true, already: true };
  if ((profile.coins || 0) < cost) return { ok: false, reason: 'سکه کافی ندارید' };
  profile.coins = (profile.coins || 0) - cost;
  if (kind === 'car') profile.unlockedCars = uniqMerge(profile.unlockedCars, [id]);
  if (kind === 'engine') profile.unlockedEngines = uniqMerge(profile.unlockedEngines, [id]);
  if (kind === 'paint') profile.unlockedPaints = uniqMerge(profile.unlockedPaints, [id]);
  if (kind === 'rim') profile.unlockedRims = uniqMerge(profile.unlockedRims, [id]);
  return { ok: true, already: false };
}

export function recordSectorBest(profile, trackId, sectorIdx, sectorMs) {
  if (sectorIdx < 0 || sectorIdx > 2 || !sectorMs || sectorMs <= 0) return { deltaMs: 0, isBest: false };
  if (!profile.sectorBests) profile.sectorBests = {};
  if (!Array.isArray(profile.sectorBests[trackId])) profile.sectorBests[trackId] = [0, 0, 0];
  const prev = profile.sectorBests[trackId][sectorIdx] || 0;
  if (!prev) {
    profile.sectorBests[trackId][sectorIdx] = Math.round(sectorMs);
    return { deltaMs: 0, isBest: true };
  }
  const deltaMs = Math.round(sectorMs - prev);
  if (sectorMs < prev) {
    profile.sectorBests[trackId][sectorIdx] = Math.round(sectorMs);
    return { deltaMs, isBest: true };
  }
  return { deltaMs, isBest: false };
}

export function recordRaceResult(profile, {
  trackId,
  laps,
  mode,
  rank,
  finishTimeMs,
  bestLapMs,
  trafficScore = 0,
  careerEvent = null
}) {
  let newBestLap = false;
  let newBestRace = false;
  let coinsEarned = 0;
  let starsEarned = 0;

  if (bestLapMs && bestLapMs > 1000) {
    const prev = profile.bestLaps[trackId];
    if (!prev || bestLapMs < prev) {
      profile.bestLaps[trackId] = Math.round(bestLapMs);
      newBestLap = true;
    }
  }

  if ((mode === 'quick' || mode === 'time_trial' || mode === 'career' || mode === 'multiplayer') && finishTimeMs && finishTimeMs > 1000) {
    const key = `${trackId}_${laps}`;
    const prev = profile.bestRaces[key];
    if (!prev || finishTimeMs < prev) {
      profile.bestRaces[key] = Math.round(finishTimeMs);
      newBestRace = true;
    }
  }

  if (mode === 'traffic') {
    if (trafficScore > (profile.bestTrafficScore || 0)) {
      profile.bestTrafficScore = Math.round(trafficScore);
    }
    coinsEarned = Math.min(800, Math.max(40, Math.round(trafficScore / 35)));
    profile.coins = (profile.coins || 0) + coinsEarned;
    profile.completedRaces = (profile.completedRaces || 0) + 1;
    return { newBestLap, newBestRace, coinsEarned, starsEarned: 0 };
  }

  if (mode === 'quick' || mode === 'multiplayer' || mode === 'career') {
    profile.completedRaces = (profile.completedRaces || 0) + 1;
    if (rank === 1) profile.wins = (profile.wins || 0) + 1;
    const pts = rank === 1 ? 100 : rank === 2 ? 70 : rank === 3 ? 45 : 25;
    profile.totalPoints = (profile.totalPoints || 0) + pts;
    coinsEarned = rank === 1 ? 160 : rank === 2 ? 110 : rank === 3 ? 75 : 45;
  } else if (mode === 'time_trial' && finishTimeMs > 1000) {
    coinsEarned = newBestLap ? 120 : 60;
  }

  if (mode === 'career' && careerEvent) {
    const finishedInTime = finishTimeMs > 0 && finishTimeMs <= (careerEvent.targetTimeSec * 1000);
    // 1 star: finish event; 2 stars: podium (<=2nd) or beat target time; 3 stars: 1st AND beat target time
    if (rank === 1 && finishedInTime) starsEarned = 3;
    else if (rank <= 2 || finishedInTime) starsEarned = 2;
    else starsEarned = 1;
    const prevStars = profile.careerStars[careerEvent.id] || 0;
    if (starsEarned > prevStars) {
      const diffStars = starsEarned - prevStars;
      coinsEarned += Math.round((careerEvent.rewardCoins / 3) * diffStars);
      profile.careerStars[careerEvent.id] = starsEarned;
    } else {
      coinsEarned += Math.round(careerEvent.rewardCoins * 0.2);
    }
  }

  profile.coins = (profile.coins || 0) + coinsEarned;
  return { newBestLap, newBestRace, coinsEarned, starsEarned };
}
