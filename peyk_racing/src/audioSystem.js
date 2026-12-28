/**
 * PEYK RACING — Procedural Web Audio Synthesizer & Haptics Wrapper
 * Generates authentic engine acoustics tied to cylinders/RPM/EV motor whine,
 * turbo spool whistle, gearshift pop, tire screech, wind rush, gravel rumble,
 * collision impact thud, countdown beeps, and lap chimes.
 */

export class AudioEngine {
  constructor() {
    this.ctx = null;
    this.master = null;
    this.engineOsc1 = null;
    this.engineOsc2 = null;
    this.engineGain = null;
    this.engineFilter = null;
    this.turboOsc = null;
    this.turboGain = null;
    this.screechGain = null;
    this.screechFilter = null;
    this.windGain = null;
    this.volume = 0.78;
    this.hapticsEnabled = true;
    this.running = false;
    this.muted = false;
    this.revPreviewTimer = 0;
  }

  unlock() {
    if (typeof window === 'undefined') return;
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    if (!this.ctx) {
      this.ctx = new AudioCtx();
      this.master = this.ctx.createGain();
      this.master.gain.value = this.muted ? 0 : this.volume;
      this.master.connect(this.ctx.destination);
      this._buildContinuousNodes();
    }
    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
  }

  _buildContinuousNodes() {
    const ctx = this.ctx;
    // Engine oscillators (fundamental + harmonic growl)
    this.engineOsc1 = ctx.createOscillator();
    this.engineOsc2 = ctx.createOscillator();
    this.engineOsc1.type = 'sawtooth';
    this.engineOsc2.type = 'triangle';
    this.engineFilter = ctx.createBiquadFilter();
    this.engineFilter.type = 'lowpass';
    this.engineFilter.frequency.value = 320;
    this.engineGain = ctx.createGain();
    this.engineGain.gain.value = 0;

    this.engineOsc1.connect(this.engineFilter);
    this.engineOsc2.connect(this.engineFilter);
    this.engineFilter.connect(this.engineGain);
    this.engineGain.connect(this.master);
    this.engineOsc1.start();
    this.engineOsc2.start();

    // Turbo / EV whine oscillator
    this.turboOsc = ctx.createOscillator();
    this.turboOsc.type = 'sine';
    this.turboGain = ctx.createGain();
    this.turboGain.gain.value = 0;
    this.turboOsc.connect(this.turboGain);
    this.turboGain.connect(this.master);
    this.turboOsc.start();

    // Filtered white noise buffer for tire screech & wind rush
    const bufLen = ctx.sampleRate * 2;
    const noiseBuf = ctx.createBuffer(1, bufLen, ctx.sampleRate);
    const data = noiseBuf.getChannelData(0);
    for (let i = 0; i < bufLen; i++) data[i] = Math.random() * 2 - 1;

    const screechSrc = ctx.createBufferSource();
    screechSrc.buffer = noiseBuf;
    screechSrc.loop = true;
    this.screechFilter = ctx.createBiquadFilter();
    this.screechFilter.type = 'bandpass';
    this.screechFilter.frequency.value = 1450;
    this.screechFilter.Q.value = 3.2;
    this.screechGain = ctx.createGain();
    this.screechGain.gain.value = 0;
    screechSrc.connect(this.screechFilter);
    this.screechFilter.connect(this.screechGain);
    this.screechGain.connect(this.master);
    screechSrc.start();

    const windSrc = ctx.createBufferSource();
    windSrc.buffer = noiseBuf;
    windSrc.loop = true;
    const windFilter = ctx.createBiquadFilter();
    windFilter.type = 'lowpass';
    windFilter.frequency.value = 420;
    this.windGain = ctx.createGain();
    this.windGain.gain.value = 0;
    windSrc.connect(windFilter);
    windFilter.connect(this.windGain);
    this.windGain.connect(this.master);
    windSrc.start();

    this.running = true;
  }

  setVolume(vol) {
    this.volume = Math.max(0, Math.min(1, vol));
    if (this.master && this.ctx) {
      this.master.gain.setTargetAtTime(this.muted ? 0 : this.volume, this.ctx.currentTime, 0.04);
    }
  }

  setMuted(m) {
    this.muted = !!m;
    this.setVolume(this.volume);
  }

  silence() {
    if (!this.running || !this.ctx) return;
    const now = this.ctx.currentTime;
    this.engineGain.gain.setTargetAtTime(0, now, 0.06);
    this.turboGain.gain.setTargetAtTime(0, now, 0.06);
    this.screechGain.gain.setTargetAtTime(0, now, 0.05);
    this.windGain.gain.setTargetAtTime(0, now, 0.05);
  }

  update(vehicle) {
    if (!this.running || !this.ctx || !vehicle) return;
    const now = this.ctx.currentTime;
    const eng = vehicle.engine;
    const es = vehicle.engineState;
    const rpmNorm = Math.max(0, Math.min(1.1, es.rpm / Math.max(1000, eng.redlineRpm)));

    if (eng.kind === 'ev') {
      // High-tech electric dual-motor harmonic whine
      this.engineGain.gain.setTargetAtTime(0.015 + Math.min(0.07, rpmNorm * 0.06), now, 0.04);
      this.engineOsc1.type = 'sine';
      this.engineOsc1.frequency.setTargetAtTime(160 + rpmNorm * 720, now, 0.03);
      this.engineOsc2.frequency.setTargetAtTime(320 + rpmNorm * 1440, now, 0.03);
      this.engineFilter.frequency.setTargetAtTime(600 + rpmNorm * 2200, now, 0.05);
      this.turboGain.gain.setTargetAtTime(Math.min(0.08, (vehicle.throttleInput * 0.05 + rpmNorm * 0.04)), now, 0.04);
      this.turboOsc.frequency.setTargetAtTime(420 + rpmNorm * 1650, now, 0.03);
    } else {
      // Authentic cylinder pitch & harmonic growl
      const baseHz = eng.audioBaseHz || 58;
      const pitch = baseHz * (0.85 + rpmNorm * 3.15);
      this.engineOsc1.type = eng.cylinders >= 8 ? 'sawtooth' : 'sawtooth';
      this.engineOsc1.frequency.setTargetAtTime(pitch, now, 0.03);
      this.engineOsc2.frequency.setTargetAtTime(pitch * (eng.cylinders === 12 ? 1.5 : 0.505), now, 0.03);
      this.engineFilter.frequency.setTargetAtTime(220 + rpmNorm * 1350 + vehicle.throttleInput * 450, now, 0.04);
      const vol = 0.055 + rpmNorm * 0.085 + vehicle.throttleInput * 0.065;
      this.engineGain.gain.setTargetAtTime(Math.min(0.24, vol), now, 0.035);

      if (eng.turbo) {
        const boostFrac = es.boostBar / Math.max(0.1, eng.turbo.maxBoostBar);
        this.turboOsc.frequency.setTargetAtTime(980 + boostFrac * 2400, now, 0.05);
        this.turboGain.gain.setTargetAtTime(boostFrac * 0.05, now, 0.05);
      } else {
        this.turboGain.gain.setTargetAtTime(0, now, 0.06);
      }
    }

    // Tire screech vs gravel rumble
    const isDirt = vehicle.surfaceType === 'dirt' || vehicle.surfaceType === 'grass';
    this.screechFilter.frequency.setTargetAtTime(isDirt ? 320 : 1480, now, 0.05);
    this.screechFilter.Q.setTargetAtTime(isDirt ? 1.1 : 3.4, now, 0.05);
    const screechAmt = isDirt
      ? Math.min(0.14, (vehicle.speedMs / 35) * 0.11 + vehicle.skidIntensity * 0.06)
      : Math.min(0.15, vehicle.skidIntensity * 0.15);
    this.screechGain.gain.setTargetAtTime(screechAmt, now, 0.04);

    // Wind rush
    const windAmt = Math.min(0.09, Math.pow(vehicle.speedMs / 85, 1.5) * 0.09);
    this.windGain.gain.setTargetAtTime(windAmt, now, 0.08);
  }

  /**
   * Short realistic engine rev preview used inside the Garage screen.
   */
  playGarageRev(engine) {
    this.unlock();
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    const baseHz = engine.audioBaseHz || 60;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    const flt = this.ctx.createBiquadFilter();
    osc.type = engine.kind === 'ev' ? 'sine' : 'sawtooth';
    flt.type = 'lowpass';
    flt.frequency.setValueAtTime(engine.kind === 'ev' ? 2400 : 850, now);
    osc.frequency.setValueAtTime(baseHz * 1.1, now);
    osc.frequency.exponentialRampToValueAtTime(baseHz * (engine.kind === 'ev' ? 5.0 : 3.6), now + 0.45);
    osc.frequency.exponentialRampToValueAtTime(baseHz * 1.25, now + 0.95);
    g.gain.setValueAtTime(0.001, now);
    g.gain.linearRampToValueAtTime(0.18, now + 0.15);
    g.gain.exponentialRampToValueAtTime(0.001, now + 1.0);
    osc.connect(flt);
    flt.connect(g);
    g.connect(this.master);
    osc.start(now);
    osc.stop(now + 1.02);
  }

  playShiftPop() {
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(140, now);
    osc.frequency.exponentialRampToValueAtTime(42, now + 0.08);
    g.gain.setValueAtTime(0.14, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
    osc.connect(g);
    g.connect(this.master);
    osc.start(now);
    osc.stop(now + 0.1);
  }

  playCollision(intensity = 5) {
    if (!this.ctx || !this.running) return;
    const vol = Math.min(0.32, 0.08 + intensity * 0.018);
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(110, now);
    osc.frequency.exponentialRampToValueAtTime(28, now + 0.22);
    g.gain.setValueAtTime(vol, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.24);
    osc.connect(g);
    g.connect(this.master);
    osc.start(now);
    osc.stop(now + 0.25);

    this.haptic(intensity > 10 ? 'heavy' : 'medium');
  }

  playCountdownBeep(isGo = false) {
    if (!this.ctx || !this.running) return;
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.value = isGo ? 880 : 440;
    g.gain.setValueAtTime(0.16, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + (isGo ? 0.36 : 0.18));
    osc.connect(g);
    g.connect(this.master);
    osc.start(now);
    osc.stop(now + (isGo ? 0.38 : 0.2));
  }

  playLapChime(isFinish = false) {
    if (!this.ctx || !this.running) return;
    const notes = isFinish ? [523, 659, 784, 1046] : [587, 880];
    const now = this.ctx.currentTime;
    notes.forEach((hz, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'triangle';
      const t = now + idx * 0.09;
      osc.frequency.value = hz;
      g.gain.setValueAtTime(0.14, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.26);
      osc.connect(g);
      g.connect(this.master);
      osc.start(t);
      osc.stop(t + 0.28);
    });
  }

  haptic(kind = 'light') {
    if (!this.hapticsEnabled) return;
    try {
      const h = window.PeykGame?.haptics;
      if (typeof h?.impact === 'function') h.impact(kind);
    } catch { /* noop */ }
  }
}
