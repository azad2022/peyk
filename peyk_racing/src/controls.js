/**
 * PEYK RACING — Touch & Keyboard Input Manager
 * Supports dual-thumb landscape touch (buttons or continuous steering slider),
 * holdable gas/brake/handbrake/nitro, manual shifting, camera/lights toggles,
 * and full keyboard fallback for desktop/emulator testing.
 */

export class InputController {
  constructor(callbacks = {}) {
    this.cb = callbacks;
    this.controlMode = 'buttons'; // 'buttons' | 'slider'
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
    this._onKeyDown = (e) => this._handleKey(e, true);
    this._onKeyUp = (e) => this._handleKey(e, false);
    this._onBlur = () => this.reset();
    window.addEventListener('keydown', this._onKeyDown);
    window.addEventListener('keyup', this._onKeyUp);
    window.addEventListener('blur', this._onBlur);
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
      const val = Math.max(-1, Math.min(1, (clientX - center) / half));
      this.touchState.sliderSteer = val;
      knobEl.style.transform = `translateX(${val * half}px)`;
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

    let steer = 0;
    if (this.controlMode === 'slider' && Math.abs(this.touchState.sliderSteer) > 0.01) {
      steer = this.touchState.sliderSteer;
    } else {
      if (this.touchState.left || kbLeft) steer -= 1;
      if (this.touchState.right || kbRight) steer += 1;
    }

    return {
      steer,
      throttle: (this.touchState.gas || kbGas) ? 1 : 0,
      brake: (this.touchState.brake || kbBrake) ? 1 : 0,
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
    this.pendingShift = 0;
  }

  dispose() {
    window.removeEventListener('keydown', this._onKeyDown);
    window.removeEventListener('keyup', this._onKeyUp);
    window.removeEventListener('blur', this._onBlur);
  }
}
