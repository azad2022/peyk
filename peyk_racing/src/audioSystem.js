/**
 * PEYK RACING — Warm Procedural Web Audio Synthesizer & Haptics Wrapper
 *
 * Tuned specifically for comfortable, realistic automotive acoustics on phone speakers:
 *  - Master DynamicsCompressor + gentle 980 Hz low-pass ceiling eliminates shrill whine & clipping.
 *  - ICE engines blend a warm triangle fundamental, deep sub-octave sine rumble, and a heavily
 *    low-passed soft-clipped exhaust growl (never raw buzzing sawtooth harmonics).
 *  - EV motors use a smooth low-mid hum (85–280 Hz) with zero high-pitched siren whine.
 *  - Turbo spool uses a subtle filtered air-whoosh instead of a piercing sine whistle.
 *  - Tire scrub & gravel use soft pink noise with low Q (never high-Q bandpass howling).
 *  - Impact thuds & gearshift pops are cooldown-throttled to avoid scraping noise spam.
 */

function createSoftClipCurve(amount = 2.4) {
  const n = 256;
  const curve = new Float32Array(n);
  const norm = Math.tanh(amount);
  for (let i = 0; i < n; i++) {
    const x = (i * 2) / (n - 1) - 1;
    curve[i] = Math.tanh(x * amount) / norm;
  }
  return curve;
}

function createPinkNoiseBuffer(ctx, seconds = 2) {
  const len = Math.floor(ctx.sampleRate * seconds);
  const buf = ctx.createBuffer(1, len, ctx.sampleRate);
  const out = buf.getChannelData(0);
  // Paul Kellet pink noise approximation (much warmer than raw white noise)
  let b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
  for (let i = 0; i < len; i++) {
    const white = Math.random() * 2 - 1;
    b0 = 0.99886 * b0 + white * 0.0555179;
    b1 = 0.99332 * b1 + white * 0.0750759;
    b2 = 0.96900 * b2 + white * 0.1538520;
    b3 = 0.86650 * b3 + white * 0.3104856;
    b4 = 0.55000 * b4 + white * 0.5329522;
    b5 = -0.7616 * b5 - white * 0.0168980;
    out[i] = Math.max(-1, Math.min(1, (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362) * 0.11));
    b6 = white * 0.115926;
  }
  return buf;
}

export class AudioEngine {
  constructor() {
    this.ctx = null;
    this.master = null;
    this.masterFilter = null;
    this.compressor = null;

    this.engineOsc1 = null;
    this.engineOsc2 = null;
    this.engineOsc3 = null;
    this.engineOsc2Gain = null;
    this.engineOsc3Gain = null;
    this.engineSubFilter = null;
    this.engineFilter = null;
    this.engineGain = null;

    this.airFilter = null;
    this.airGain = null;
    this.scrubFilter = null;
    this.scrubGain = null;
    this.windGain = null;

    this.volume = 0.62;
    this.engineVolume = 0.72;
    this.sfxVolume = 0.78;
    this.hapticsEnabled = true;
    this.running = false;
    this.muted = false;
    this._lastShiftAt = 0;
    this._lastImpactAt = 0;
  }

  unlock() {
    if (typeof window === 'undefined') return;
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    if (!this.ctx) {
      this.ctx = new AudioCtx();
      this.compressor = this.ctx.createDynamicsCompressor();
      this.compressor.threshold.value = -14;
      this.compressor.knee.value = 18;
      this.compressor.ratio.value = 5;
      this.compressor.attack.value = 0.008;
      this.compressor.release.value = 0.16;

      // Global warm ceiling keeps tiny phone speakers completely free of harsh whine
      this.masterFilter = this.ctx.createBiquadFilter();
      this.masterFilter.type = 'lowpass';
      this.masterFilter.frequency.value = 980;
      this.masterFilter.Q.value = 0.65;

      this.master = this.ctx.createGain();
      this.master.gain.value = this.muted ? 0 : this.volume * 0.72;

      this.compressor.connect(this.masterFilter);
      this.masterFilter.connect(this.master);
      this.master.connect(this.ctx.destination);
      this._buildContinuousNodes();
    }
    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
  }

  _buildContinuousNodes() {
    const ctx = this.ctx;

    // 3-layer warm engine synth -> soft saturator -> lowpass -> gain
    this.engineOsc1 = ctx.createOscillator();
    this.engineOsc1.type = 'triangle';

    this.engineOsc2 = ctx.createOscillator();
    this.engineOsc2.type = 'sine';
    this.engineOsc2Gain = ctx.createGain();
    this.engineOsc2Gain.gain.value = 0.55;

    this.engineOsc3 = ctx.createOscillator();
    this.engineOsc3.type = 'sawtooth';
    this.engineSubFilter = ctx.createBiquadFilter();
    this.engineSubFilter.type = 'lowpass';
    this.engineSubFilter.frequency.value = 240;
    this.engineSubFilter.Q.value = 0.7;
    this.engineOsc3Gain = ctx.createGain();
    this.engineOsc3Gain.gain.value = 0.22;

    const shaper = ctx.createWaveShaper();
    shaper.curve = createSoftClipCurve(1.8);
    shaper.oversample = 'none';

    this.engineFilter = ctx.createBiquadFilter();
    this.engineFilter.type = 'lowpass';
    this.engineFilter.frequency.value = 220;
    this.engineFilter.Q.value = 0.95;

    this.engineGain = ctx.createGain();
    this.engineGain.gain.value = 0;

    this.engineOsc1.connect(shaper);
    this.engineOsc2.connect(this.engineOsc2Gain);
    this.engineOsc2Gain.connect(shaper);
    this.engineOsc3.connect(this.engineSubFilter);
    this.engineSubFilter.connect(this.engineOsc3Gain);
    this.engineOsc3Gain.connect(shaper);

    shaper.connect(this.engineFilter);
    this.engineFilter.connect(this.engineGain);
    this.engineGain.connect(this.compressor);

    this.engineOsc1.start();
    this.engineOsc2.start();
    this.engineOsc3.start();

    // Shared warm pink noise buffer for turbo air-whoosh, tire scrub, gravel & wind
    const noiseBuf = createPinkNoiseBuffer(ctx, 2);

    // Subtle turbo spool air-whoosh (replaces harsh 1–3.4 kHz sine whistle)
    const airSrc = ctx.createBufferSource();
    airSrc.buffer = noiseBuf;
    airSrc.loop = true;
    this.airFilter = ctx.createBiquadFilter();
    this.airFilter.type = 'bandpass';
    this.airFilter.frequency.value = 560;
    this.airFilter.Q.value = 0.85;
    this.airGain = ctx.createGain();
    this.airGain.gain.value = 0;
    airSrc.connect(this.airFilter);
    this.airFilter.connect(this.airGain);
    this.airGain.connect(this.compressor);
    airSrc.start();

    // Soft tire rubber scrub / dirt rumble
    const scrubSrc = ctx.createBufferSource();
    scrubSrc.buffer = noiseBuf;
    scrubSrc.loop = true;
    this.scrubFilter = ctx.createBiquadFilter();
    this.scrubFilter.type = 'bandpass';
    this.scrubFilter.frequency.value = 540;
    this.scrubFilter.Q.value = 0.8;
    this.scrubGain = ctx.createGain();
    this.scrubGain.gain.value = 0;
    scrubSrc.connect(this.scrubFilter);
    this.scrubFilter.connect(this.scrubGain);
    this.scrubGain.connect(this.compressor);
    scrubSrc.start();

    // Gentle wind rush
    const windSrc = ctx.createBufferSource();
    windSrc.buffer = noiseBuf;
    windSrc.loop = true;
    const windFilter = ctx.createBiquadFilter();
    windFilter.type = 'lowpass';
    windFilter.frequency.value = 280;
    this.windGain = ctx.createGain();
    this.windGain.gain.value = 0;
    windSrc.connect(windFilter);
    windFilter.connect(this.windGain);
    this.windGain.connect(this.compressor);
    windSrc.start();

    this.running = true;
  }

  setVolume(vol) {
    this.volume = Math.max(0, Math.min(1, vol));
    if (this.master && this.ctx) {
      this.master.gain.setTargetAtTime(this.muted ? 0 : this.volume * 0.78, this.ctx.currentTime, 0.05);
    }
  }

  setEngineVolume(vol) {
    this.engineVolume = Math.max(0, Math.min(1, vol));
  }

  setSfxVolume(vol) {
    this.sfxVolume = Math.max(0, Math.min(1, vol));
  }

  setMuted(m) {
    this.muted = !!m;
    this.setVolume(this.volume);
  }

  silence() {
    if (!this.running || !this.ctx) return;
    const now = this.ctx.currentTime;
    this.engineGain.gain.setTargetAtTime(0, now, 0.06);
    this.airGain.gain.setTargetAtTime(0, now, 0.06);
    this.scrubGain.gain.setTargetAtTime(0, now, 0.05);
    this.windGain.gain.setTargetAtTime(0, now, 0.05);
  }

  update(vehicle) {
    if (!this.running || !this.ctx || !vehicle) return;
    const now = this.ctx.currentTime;
    const eng = vehicle.engine;
    const es = vehicle.engineState;
    const rpmNorm = Math.max(0, Math.min(1.05, es.rpm / Math.max(1000, eng.redlineRpm)));
    const thr = Math.max(0, Math.min(1, vehicle.throttleInput || 0));

    if (eng.kind === 'ev') {
      // Smooth, quiet futuristic low-mid electric hum (zero shrill sine shriek)
      if (this.engineOsc1.type !== 'sine') this.engineOsc1.type = 'sine';
      this.engineOsc1.frequency.setTargetAtTime(86 + rpmNorm * 190, now, 0.05);
      this.engineOsc2.frequency.setTargetAtTime((86 + rpmNorm * 190) * 1.5, now, 0.05);
      this.engineOsc2Gain.gain.setTargetAtTime(0.18, now, 0.06);
      this.engineOsc3Gain.gain.setTargetAtTime(0, now, 0.06);
      this.engineFilter.frequency.setTargetAtTime(210 + rpmNorm * 260, now, 0.06);
      const eVol = (0.015 + rpmNorm * 0.048 + thr * 0.025) * this.engineVolume;
      this.engineGain.gain.setTargetAtTime(eVol, now, 0.05);
      this.airGain.gain.setTargetAtTime(0, now, 0.06);
    } else {
      // Warm, deep cylinder note: throttle adds richness & growl without harshness
      if (this.engineOsc1.type !== 'triangle') this.engineOsc1.type = 'triangle';
      const rawBase = eng.audioBaseHz || 54;
      const baseHz = Math.max(40, Math.min(68, rawBase));
      const pitch = baseHz * (0.85 + rpmNorm * 2.05);

      this.engineOsc1.frequency.setTargetAtTime(pitch, now, 0.045);
      const harmMul = eng.cylinders === 12 ? 1.5 : 0.503;
      this.engineOsc2.frequency.setTargetAtTime(pitch * harmMul, now, 0.045);
      this.engineOsc2Gain.gain.setTargetAtTime(eng.cylinders === 12 ? 0.22 : 0.58, now, 0.06);

      this.engineOsc3.frequency.setTargetAtTime(pitch * 0.996, now, 0.045);
      this.engineSubFilter.frequency.setTargetAtTime(125 + rpmNorm * 310 + thr * 95, now, 0.055);
      this.engineOsc3Gain.gain.setTargetAtTime(0.16 + thr * 0.14, now, 0.055);

      this.engineFilter.frequency.setTargetAtTime(140 + rpmNorm * 380 + thr * 120, now, 0.055);
      const vol = (0.048 + rpmNorm * 0.068 + thr * 0.042) * this.engineVolume;
      this.engineGain.gain.setTargetAtTime(Math.min(0.18, vol), now, 0.05);

      if (eng.turbo) {
        const boostFrac = Math.max(0, Math.min(1, es.boostBar / Math.max(0.1, eng.turbo.maxBoostBar)));
        this.airFilter.frequency.setTargetAtTime(500 + boostFrac * 240, now, 0.07);
        this.airGain.gain.setTargetAtTime(boostFrac * 0.022 * this.engineVolume, now, 0.07);
      } else {
        this.airGain.gain.setTargetAtTime(0, now, 0.07);
      }
    }

    // Soft tire rubber scrub vs gravel rumble
    const isDirt = vehicle.surfaceType === 'dirt' || vehicle.surfaceType === 'grass';
    this.scrubFilter.frequency.setTargetAtTime(isDirt ? 210 : (500 + Math.min(180, vehicle.speedMs * 2.4)), now, 0.06);
    this.scrubFilter.Q.setTargetAtTime(isDirt ? 0.75 : 0.85, now, 0.06);
    const scrubAmt = (isDirt
      ? Math.min(0.085, (vehicle.speedMs / 36) * 0.065 + vehicle.skidIntensity * 0.03)
      : Math.min(0.062, Math.max(0, vehicle.skidIntensity - 0.18) * 0.075)) * this.sfxVolume;
    this.scrubGain.gain.setTargetAtTime(scrubAmt, now, 0.05);

    // Subtle wind rush at high speed
    const windAmt = Math.min(0.048, Math.pow(vehicle.speedMs / 85, 1.6) * 0.048) * this.sfxVolume;
    this.windGain.gain.setTargetAtTime(windAmt, now, 0.09);
  }

  /**
   * Warm, comfortable engine rev preview used inside the Garage screen.
   */
  playGarageRev(engine) {
    this.unlock();
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    const baseHz = Math.max(40, Math.min(68, engine.audioBaseHz || 54));
    const isEv = engine.kind === 'ev';

    const osc = this.ctx.createOscillator();
    const sub = this.ctx.createOscillator();
    const flt = this.ctx.createBiquadFilter();
    const g = this.ctx.createGain();
    const subG = this.ctx.createGain();

    osc.type = isEv ? 'sine' : 'triangle';
    sub.type = 'sine';
    subG.gain.value = isEv ? 0.18 : 0.48;

    flt.type = 'lowpass';
    flt.Q.value = 0.8;
    flt.frequency.setValueAtTime(isEv ? 240 : 180, now);
    flt.frequency.exponentialRampToValueAtTime(isEv ? 420 : 540, now + 0.40);
    flt.frequency.exponentialRampToValueAtTime(isEv ? 200 : 170, now + 0.92);

    const startHz = isEv ? 92 : baseHz * 1.05;
    const peakHz = isEv ? 260 : baseHz * 2.55;
    osc.frequency.setValueAtTime(startHz, now);
    osc.frequency.exponentialRampToValueAtTime(peakHz, now + 0.42);
    osc.frequency.exponentialRampToValueAtTime(startHz * 1.1, now + 0.92);

    sub.frequency.setValueAtTime(startHz * (isEv ? 1.5 : 0.5), now);
    sub.frequency.exponentialRampToValueAtTime(peakHz * (isEv ? 1.5 : 0.5), now + 0.42);
    sub.frequency.exponentialRampToValueAtTime(startHz * (isEv ? 1.5 : 0.5) * 1.1, now + 0.92);

    g.gain.setValueAtTime(0.001, now);
    g.gain.linearRampToValueAtTime(0.14, now + 0.14);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.96);

    osc.connect(flt);
    sub.connect(subG);
    subG.connect(flt);
    flt.connect(g);
    g.connect(this.compressor);
    osc.start(now);
    sub.start(now);
    osc.stop(now + 0.98);
    sub.stop(now + 0.98);
  }

  playShiftPop() {
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    if (now - this._lastShiftAt < 0.14) return;
    this._lastShiftAt = now;

    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(108, now);
    osc.frequency.exponentialRampToValueAtTime(38, now + 0.085);
    g.gain.setValueAtTime(0.09, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.095);
    osc.connect(g);
    g.connect(this.compressor);
    osc.start(now);
    osc.stop(now + 0.10);
  }

  playCollision(intensity = 5) {
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    if (now - this._lastImpactAt < 0.20) return;
    this._lastImpactAt = now;

    const vol = Math.min(0.20, 0.06 + intensity * 0.011);
    const osc = this.ctx.createOscillator();
    const flt = this.ctx.createBiquadFilter();
    const g = this.ctx.createGain();

    osc.type = 'triangle';
    osc.frequency.setValueAtTime(92, now);
    osc.frequency.exponentialRampToValueAtTime(30, now + 0.19);
    flt.type = 'lowpass';
    flt.frequency.value = 260;

    g.gain.setValueAtTime(vol, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.21);

    osc.connect(flt);
    flt.connect(g);
    g.connect(this.compressor);
    osc.start(now);
    osc.stop(now + 0.22);

    this.haptic(intensity > 10 ? 'heavy' : 'medium');
  }

  playCountdownBeep(isGo = false) {
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.value = isGo ? 587 : 392;
    g.gain.setValueAtTime(0.001, now);
    g.gain.linearRampToValueAtTime(0.11, now + 0.015);
    g.gain.exponentialRampToValueAtTime(0.001, now + (isGo ? 0.30 : 0.16));
    osc.connect(g);
    g.connect(this.compressor);
    osc.start(now);
    osc.stop(now + (isGo ? 0.32 : 0.18));
  }

  playLapChime(isFinish = false) {
    if (!this.ctx || !this.running) return;
    const notes = isFinish ? [392, 494, 587, 784] : [440, 587];
    const now = this.ctx.currentTime;
    notes.forEach((hz, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'triangle';
      const t = now + idx * 0.095;
      osc.frequency.value = hz;
      g.gain.setValueAtTime(0.001, t);
      g.gain.linearRampToValueAtTime(0.095 * this.sfxVolume, t + 0.015);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.24);
      osc.connect(g);
      g.connect(this.compressor);
      osc.start(t);
      osc.stop(t + 0.26);
    });
  }

  playUiClick() {
    if (!this.ctx || !this.running || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(520, now);
    osc.frequency.exponentialRampToValueAtTime(340, now + 0.045);
    g.gain.setValueAtTime(0.055 * this.sfxVolume, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.05);
    osc.connect(g);
    g.connect(this.compressor);
    osc.start(now);
    osc.stop(now + 0.055);
  }

  playNearMiss(combo = 1) {
    if (!this.ctx || !this.running || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'triangle';
    const base = 360 + Math.min(8, combo) * 42;
    osc.frequency.setValueAtTime(base, now);
    osc.frequency.exponentialRampToValueAtTime(base * 1.45, now + 0.14);
    g.gain.setValueAtTime(0.001, now);
    g.gain.linearRampToValueAtTime(0.08 * this.sfxVolume, now + 0.02);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.16);
    osc.connect(g);
    g.connect(this.compressor);
    osc.start(now);
    osc.stop(now + 0.18);
    this.haptic('light');
  }

  playRewardChime() {
    if (!this.ctx || !this.running || this.sfxVolume <= 0.01) return;
    const notes = [523, 659, 784];
    const now = this.ctx.currentTime;
    notes.forEach((hz, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sine';
      const t = now + idx * 0.075;
      osc.frequency.value = hz;
      g.gain.setValueAtTime(0.001, t);
      g.gain.linearRampToValueAtTime(0.075 * this.sfxVolume, t + 0.012);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.22);
      osc.connect(g);
      g.connect(this.compressor);
      osc.start(t);
      osc.stop(t + 0.24);
    });
  }

  haptic(kind = 'light') {
    if (!this.hapticsEnabled) return;
    try {
      const h = window.PeykGame?.haptics;
      if (typeof h?.impact === 'function') h.impact(kind);
    } catch { /* noop */ }
  }

  dispose() {
    this.silence();
    this.running = false;
    try {
      this.ctx?.close?.();
    } catch { /* noop */ }
    this.ctx = null;
  }
}
