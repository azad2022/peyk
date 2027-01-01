/**
 * PEYK RACING — Touch, Keyboard & Optional Device-Tilt Input Manager
 * Supports dual-thumb landscape touch (buttons or continuous steering slider),
 * adjustable steering sensitivity, optional auto-gas, manual shifting,
 * quick reset (KeyR), camera/lights toggles, and real DeviceOrientationEvent tilt
 * (activated only when the WebView actually delivers non-null sensor readings).
 */

export class InputController {
  constructor(callbacks = {}) {
    this.cb = callbacks;
    this.controlMode = 'buttons'; // 'buttons' | 'slider' | 'tilt'
    this.steeringSensitivity = 1.0; // 0.5..1.6
    this.autoGas = false;
    this.tiltEnabled = false;
    this.tiltSupported = false;
    this.tiltSteer = 0;

    this.touchState = {
      left: false,
      right: false,
      sliderSteer: 0,
      gas: false,
      brake: false,
      handbrake: false,
      nitro: false
    };
    this.keys = new Set();
    this.pendingShift = 0;
    this._boundElements = [];
    this._analogSteerSmoothed = 0;

    this._onKeyDown = (e) => this._handleKey(e, true);
    this._onKeyUp = (e) => this._handleKey(e, false);
    this._onBlur = () => this.reset();
    this._onOrient = (e) => this._handleOrientation(e);

    if (typeof window !== 'undefined') {
      window.addEventListener('keydown', this._onKeyDown);
      window.addEventListener('keyup', this._onKeyUp);
      window.addEventListener('blur', this._onBlur);
      if ('DeviceOrientationEvent' in window) {
        window.addEventListener('deviceorientation', this._onOrient, { passive: true });
      }
    }
  }

  _handleOrientation(e) {
    if (!e || (e.beta == null && e.gamma == null)) return;
    if (Math.abs(e.beta || 0) < 0.01 && Math.abs(e.gamma || 0) < 0.01) return;
    this.tiltSupported = true;
    if (!this.tiltEnabled) return;
    // Landscape phone tilt: beta controls left/right tilt angle relative to upright hold
    const orient = (typeof screen !== 'undefined' && screen.orientation?.angle) || (typeof window !== 'undefined' ? (window.orientation || 0) : 0);
    let rawAngle = e.beta || 0;
    if (orient === -90 || orient === 270) rawAngle = -rawAngle;
    const deadZone = 3.0;
    if (Math.abs(rawAngle) < deadZone) {
      this.tiltSteer = 0;
    } else {
      const s = (rawAngle - Math.sign(rawAngle) * deadZone) / 24.0;
      this.tiltSteer = Math.max(-1, Math.min(1, s * this.steeringSensitivity));
    }
  }

  _handleKey(e, down) {
    const code = e.code;
    if (['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Space'].includes(code)) {
      e.preventDefault();
    }
    if (down) {
      if (!this.keys.has(code)) {
        if (code === 'KeyC') this.cb.onCycleCamera?.();
        if (code === 'KeyL') this.cb.onToggleLights?.();
        if (code === 'KeyR') this.cb.onResetVehicle?.();
        if (code === 'KeyE') this.pendingShift = 1;
        if (code === 'KeyQ') this.pendingShift = -1;
        if (code === 'Escape' || code === 'KeyP') this.cb.onPauseToggle?.();
      }
      this.keys.add(code);
    } else {
      this.keys.delete(code);
    }
  }

  bindHoldButton(el, prop) {
    if (!el) return;
    const activeIds = new Set();
    const sync = () => {
      const pressed = activeIds.size > 0;
      this.touchState[prop] = pressed;
      el.classList.toggle('active', pressed);
    };
    const down = (e) => {
      if (e && e.cancelable) e.preventDefault();
      activeIds.add(e.pointerId);
      try { el.setPointerCapture?.(e.pointerId); } catch { /* noop */ }
      this.cb.onInteract?.();
      sync();
    };
    const up = (e) => {
      if (e && e.cancelable) e.preventDefault();
      activeIds.delete(e.pointerId);
      sync();
    };
    el.addEventListener('pointerdown', down);
    el.addEventListener('pointerup', up);
    el.addEventListener('pointercancel', up);
    el.addEventListener('lostpointercapture', up);
    el.addEventListener('contextmenu', (e) => e.preventDefault());
    this._boundElements.push([el, down, up]);
  }

  bindSteerSlider(trackEl, knobEl) {
    if (!trackEl || !knobEl) return;
    let activeId = null;

    const updateFromClientX = (clientX) => {
      const rect = trackEl.getBoundingClientRect();
      const center = rect.left + rect.width * 0.5;
      const half = Math.max(10, rect.width * 0.46);
      const raw = Math.max(-1, Math.min(1, (clientX - center) / half));
      this.touchState.sliderSteer = raw;
      knobEl.style.transform = `translateX(${raw * half}px)`;
    };

    const onDown = (e) => {
      if (e.cancelable) e.preventDefault();
      this.cb.onInteract?.();
      activeId = e.pointerId;
      try { trackEl.setPointerCapture?.(e.pointerId); } catch { /* noop */ }
      updateFromClientX(e.clientX);
    };
    const onMove = (e) => {
      if (activeId !== e.pointerId) return;
      if (e.cancelable) e.preventDefault();
      updateFromClientX(e.clientX);
    };
    const onUp = (e) => {
      if (activeId !== e.pointerId) return;
      activeId = null;
      this.touchState.sliderSteer = 0;
      knobEl.style.transform = 'translateX(0px)';
    };

    trackEl.addEventListener('pointerdown', onDown);
    trackEl.addEventListener('pointermove', onMove);
    trackEl.addEventListener('pointerup', onUp);
    trackEl.addEventListener('pointercancel', onUp);
    trackEl.addEventListener('lostpointercapture', onUp);
    this._boundElements.push([trackEl, onDown, onUp]);
  }

  setControlMode(mode) {
    this.controlMode = mode === 'slider' ? 'slider' : 'buttons';
    this.touchState.left = false;
    this.touchState.right = false;
    this.touchState.sliderSteer = 0;
    this._analogSteerSmoothed = 0;
  }

  setSensitivity(val) {
    this.steeringSensitivity = Math.max(0.5, Math.min(1.6, Number(val) || 1.0));
  }

  setAutoGas(enabled) {
    this.autoGas = !!enabled;
  }

  setTiltEnabled(enabled) {
    this.tiltEnabled = !!enabled;
    if (!enabled) this.tiltSteer = 0;
  }

  queueShift(delta) {
    this.pendingShift = delta;
  }

  consumeShift() {
    const d = this.pendingShift;
    this.pendingShift = 0;
    return d;
  }

  sample() {
    const kbLeft = this.keys.has('ArrowLeft') || this.keys.has('KeyA');
    const kbRight = this.keys.has('ArrowRight') || this.keys.has('KeyD');
    const kbGas = this.keys.has('ArrowUp') || this.keys.has('KeyW');
    const kbBrake = this.keys.has('ArrowDown') || this.keys.has('KeyS');
    const kbHb = this.keys.has('Space');
    const kbNitro = this.keys.has('ShiftLeft') || this.keys.has('ShiftRight') || this.keys.has('KeyN');

    let rawSteer = 0;
    const touchOverride = this.touchState.left || this.touchState.right || kbLeft || kbRight;
    if (this.controlMode === 'slider' && Math.abs(this.touchState.sliderSteer) > 0.01) {
      rawSteer = Math.max(-1, Math.min(1, this.touchState.sliderSteer * this.steeringSensitivity));
    } else if (touchOverride) {
      if (this.touchState.left || kbLeft) rawSteer -= 1;
      if (this.touchState.right || kbRight) rawSteer += 1;
      rawSteer = Math.max(-1, Math.min(1, rawSteer * Math.min(1.25, this.steeringSensitivity)));
    } else if (this.tiltEnabled && this.tiltSupported) {
      rawSteer = this.tiltSteer;
    }

    // Smooth analog-feel steering ramp (faster return to center than turn-in)
    const rate = Math.abs(rawSteer) > Math.abs(this._analogSteerSmoothed) ? 0.34 : 0.48;
    this._analogSteerSmoothed += (rawSteer - this._analogSteerSmoothed) * rate;
    if (Math.abs(this._analogSteerSmoothed) < 0.008 && rawSteer === 0) this._analogSteerSmoothed = 0;

    const brake = (this.touchState.brake || kbBrake) ? 1 : 0;
    const throttle = (this.touchState.gas || kbGas || (this.autoGas && brake < 0.1)) ? 1 : 0;

    return {
      steer: this._analogSteerSmoothed,
      throttle,
      brake,
      handbrake: (this.touchState.handbrake || kbHb) ? 1 : 0,
      nitro: (this.touchState.nitro || kbNitro) ? 1 : 0
    };
  }

  reset() {
    this.keys.clear();
    this.touchState.left = false;
    this.touchState.right = false;
    this.touchState.sliderSteer = 0;
    this.touchState.gas = false;
    this.touchState.brake = false;
    this.touchState.handbrake = false;
    this.touchState.nitro = false;
    this.tiltSteer = 0;
    this._analogSteerSmoothed = 0;
    this.pendingShift = 0;
  }

  dispose() {
    if (typeof window !== 'undefined') {
      window.removeEventListener('keydown', this._onKeyDown);
      window.removeEventListener('keyup', this._onKeyUp);
      window.removeEventListener('blur', this._onBlur);
      if ('DeviceOrientationEvent' in window) {
        window.removeEventListener('deviceorientation', this._onOrient);
      }
    }
  }
}
