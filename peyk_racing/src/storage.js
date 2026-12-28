/**
 * PEYK RACING — Persistent Storage Wrapper
 * Exclusively uses PeykGame.storage (never relies on localStorage),
 * with safe in-memory fallback for standalone browser/Node testing.
 */

const STORAGE_KEY = 'peyk_racing_profile_v1';

export const DEFAULT_PROFILE = {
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
  quality: 'medium', // 'low' | 'medium' | 'high'
  volume: 0.78,
  hapticsEnabled: true,
  cameraMode: 0, // 0 chase, 1 hood, 2 cockpit
  completedRaces: 0,
  wins: 0,
  totalPoints: 0,
  bestLaps: {}, // { [trackId]: ms }
  bestRaces: {} // { [trackId_laps]: ms }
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

export async function loadProfile() {
  try {
    let raw = null;
    if (hasPeykStorage()) {
      raw = await withTimeout(window.PeykGame.storage.get(STORAGE_KEY), 1500);
    } else {
      raw = memFallback.get(STORAGE_KEY) || null;
    }
    if (!raw) return { ...DEFAULT_PROFILE, bestLaps: {}, bestRaces: {} };
    const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw;
    return {
      ...DEFAULT_PROFILE,
      ...parsed,
      bestLaps: parsed && typeof parsed.bestLaps === 'object' ? { ...parsed.bestLaps } : {},
      bestRaces: parsed && typeof parsed.bestRaces === 'object' ? { ...parsed.bestRaces } : {}
    };
  } catch {
    return { ...DEFAULT_PROFILE, bestLaps: {}, bestRaces: {} };
  }
}

export async function saveProfile(profile) {
  try {
    const serialized = JSON.stringify(profile);
    if (serialized.length > 60000) return false; // Stay well under 64KB PeykGame limit
    if (hasPeykStorage()) {
      await window.PeykGame.storage.set(STORAGE_KEY, profile);
    } else {
      memFallback.set(STORAGE_KEY, serialized);
    }
    return true;
  } catch {
    return false;
  }
}

export function recordRaceResult(profile, { trackId, laps, mode, rank, finishTimeMs, bestLapMs }) {
  let newBestLap = false;
  let newBestRace = false;

  if (bestLapMs && bestLapMs > 1000) {
    const prev = profile.bestLaps[trackId];
    if (!prev || bestLapMs < prev) {
      profile.bestLaps[trackId] = Math.round(bestLapMs);
      newBestLap = true;
    }
  }

  if ((mode === 'quick' || mode === 'time_trial' || mode === 'multiplayer') && finishTimeMs && finishTimeMs > 1000) {
    const key = `${trackId}_${laps}`;
    const prev = profile.bestRaces[key];
    if (!prev || finishTimeMs < prev) {
      profile.bestRaces[key] = Math.round(finishTimeMs);
      newBestRace = true;
    }
  }

  if (mode === 'quick' || mode === 'multiplayer') {
    profile.completedRaces = (profile.completedRaces || 0) + 1;
    if (rank === 1) profile.wins = (profile.wins || 0) + 1;
    const pts = rank === 1 ? 100 : rank === 2 ? 70 : rank === 3 ? 45 : 25;
    profile.totalPoints = (profile.totalPoints || 0) + pts;
  }

  return { newBestLap, newBestRace };
}
