/**
 * PEYK RACING — Multi-Mode Camera Controller
 *  - Mode 0: Dynamic Chase Camera (spring-damped, speed FOV kick, shake on impact)
 *  - Mode 1: Hood Camera (low, dramatic sense of speed)
 *  - Mode 2: Cockpit Camera (inside cabin looking over turning steering wheel)
 *  - Garage Orbit Camera (touch/mouse drag & zoom)
 */

import * as THREE from '../libs/three.module.js';

export const CAMERA_LABELS = ['تعقیب', 'کاپوت', 'کابین'];

export class CameraController {
  constructor(camera) {
    this.camera = camera;
    this.mode = 0;
    this.pos = new THREE.Vector3(0, 4, 8);
    this.look = new THREE.Vector3(0, 1, 0);
    this.initialized = false;
    this.shake = 0;
    // Garage orbit state
    this.orbitYaw = 0.65;
    this.orbitPitch = 0.24;
    this.orbitDist = 6.2;
    this.autoOrbit = true;
    this._tmpPos = new THREE.Vector3();
    this._tmpLook = new THREE.Vector3();
  }

  cycleMode() {
    this.mode = (this.mode + 1) % 3;
    this.initialized = false;
    return this.mode;
  }

  setMode(m) {
    this.mode = ((m % 3) + 3) % 3;
    this.initialized = false;
  }

  addShake(amount) {
    this.shake = Math.min(0.65, this.shake + amount);
  }

  reset() {
    this.initialized = false;
    this.shake = 0;
  }

  updateRaceCamera(vehicle, dtSec, track = null) {
    const car = vehicle.car;
    const sinY = Math.sin(vehicle.yaw);
    const cosY = Math.cos(vehicle.yaw);
    const fwdX = -sinY, fwdZ = -cosY;
    const rightX = cosY, rightZ = -sinY;

    const speedNorm = Math.min(1, vehicle.speedMs / 75);
    const desiredFov = this.mode === 0
      ? (60 + speedNorm * 16 + (vehicle.nitroActive ? 6 : 0))
      : (this.mode === 1 ? 66 + speedNorm * 12 : 68 + speedNorm * 8);

    const nextFov = this.camera.fov + (desiredFov - this.camera.fov) * (1 - Math.exp(-7 * dtSec));
    if (Math.abs(nextFov - this.camera.fov) > 0.35) {
      this.camera.fov = nextFov;
      this.camera.updateProjectionMatrix();
    }

    const targetPos = this._tmpPos;
    const targetLook = this._tmpLook;

    if (this.mode === 0) {
      // Chase camera: trails behind and above, slight corner drift swing
      const backDist = car.length * 1.48 + speedNorm * 1.3;
      const height = car.height * 1.95 + 0.35;
      const driftSwing = Math.max(-1.6, Math.min(1.6, -vehicle.lateralSpeedMs * 0.14));
      targetPos.set(
        vehicle.x - fwdX * backDist + rightX * driftSwing,
        vehicle.y + height,
        vehicle.z - fwdZ * backDist + rightZ * driftSwing
      );
      targetLook.set(
        vehicle.x + fwdX * 6.5,
        vehicle.y + car.height * 0.65,
        vehicle.z + fwdZ * 6.5
      );
    } else if (this.mode === 1) {
      // Hood camera
      targetPos.set(
        vehicle.x + fwdX * (car.length * 0.12),
        vehicle.y + car.height * 0.78 + 0.25,
        vehicle.z + fwdZ * (car.length * 0.12)
      );
      targetLook.set(
        vehicle.x + fwdX * 26,
        vehicle.y + car.height * 0.56,
        vehicle.z + fwdZ * 26
      );
    } else {
      // Cockpit camera (driver seat left side looking past turning steering wheel)
      const seatOffsetRight = -car.width * 0.18;
      const seatBack = -0.10;
      targetPos.set(
        vehicle.x + rightX * seatOffsetRight - fwdX * seatBack,
        vehicle.y + car.height * 0.76,
        vehicle.z + rightZ * seatOffsetRight - fwdZ * seatBack
      );
      targetLook.set(
        vehicle.x + fwdX * 20 + rightX * seatOffsetRight * 0.5,
        vehicle.y + car.height * 0.62 - vehicle.pitch * 3.0,
        vehicle.z + fwdZ * 20 + rightZ * seatOffsetRight * 0.5
      );
    }

    if (!this.initialized) {
      this.pos.copy(targetPos);
      this.look.copy(targetLook);
      this.initialized = true;
    } else if (this.mode !== 0) {
      const rigidSmooth = 1 - Math.exp(-22 * dtSec);
      this.pos.lerp(targetPos, rigidSmooth);
      this.look.lerp(targetLook, rigidSmooth);
    } else {
      const followRate = 1 - Math.exp(-10.5 * dtSec);
      const lookRate = 1 - Math.exp(-15 * dtSec);
      this.pos.lerp(targetPos, followRate);
      this.look.lerp(targetLook, lookRate);
    }

    // Prevent chase camera from clipping into tunnels, terrain, or solid buildings/obstacles
    if (this.mode === 0 && track) {
      // Check line-of-sight from car to camera against solid obstacles
      const obs = track.obstacles;
      if (obs && obs.length > 0) {
        const vx0 = vehicle.x;
        const vz0 = vehicle.z;
        const rayX = this.pos.x - vx0;
        const rayZ = this.pos.z - vz0;
        const rayLen = Math.hypot(rayX, rayZ);
        if (rayLen > 0.5) {
          const dirX = rayX / rayLen;
          const dirZ = rayZ / rayLen;
          let maxSafeDist = rayLen;
          for (let i = 0; i < obs.length; i++) {
            const ob = obs[i];
            if (ob.kind === 'bush' || ob.kind === 'sign') continue;
            const ox = ob.x - vx0;
            const oz = ob.z - vz0;
            const proj = ox * dirX + oz * dirZ;
            if (proj <= 0.3 || proj >= maxSafeDist + ob.r) continue;
            const perpSq = (ox * ox + oz * oz) - proj * proj;
            const padR = ob.r + 0.85;
            if (perpSq < padR * padR) {
              const hitDist = proj - Math.sqrt(Math.max(0, padR * padR - perpSq));
              if (hitDist > 1.8 && hitDist < maxSafeDist) {
                maxSafeDist = hitDist;
              }
            }
          }
          if (maxSafeDist < rayLen) {
            this.pos.x = vx0 + dirX * maxSafeDist;
            this.pos.z = vz0 + dirZ * maxSafeDist;
          }
        }
      }

      // Clamp height above terrain surface
      if (typeof track.terrainHeightAt === 'function') {
        const groundY = track.terrainHeightAt(this.pos.x, this.pos.z);
        if (this.pos.y < groundY + 1.15) {
          this.pos.y = groundY + 1.15;
        }
      }

      // Clamp height inside tunnel arch so camera never pokes above tunnel roof
      if (typeof track.sampleClosestPoint === 'function') {
        const cInfo = track.sampleClosestPoint(this.pos.x, this.pos.z, vehicle._trackIdx ?? -1);
        const vInfo = track.sampleClosestPoint(vehicle.x, vehicle.z, vehicle._trackIdx ?? -1);
        if (cInfo?.sample?.isTunnel || vInfo?.sample?.isTunnel) {
          const roadY = Math.min(cInfo?.y ?? vehicle.y, vInfo?.y ?? vehicle.y);
          const ceilY = roadY + 4.85;
          if (this.pos.y > ceilY) this.pos.y = ceilY;
          if (this.pos.y < roadY + 1.55) this.pos.y = roadY + 1.55;
        }
      }
    }

    // Impact shake (kept subtle and smooth on mobile)
    this.shake = Math.max(0, this.shake - dtSec * 3.2);
    const impactShake = vehicle.lastImpactImpulse > 2.4 ? vehicle.lastImpactImpulse * 0.018 : 0;
    const offroadShake = (vehicle.offroadFactor > 0.35 && vehicle.speedMs > 12) ? 0.014 : 0;
    const sAmt = Math.min(0.28, Math.max(this.shake, impactShake, offroadShake));
    const jx = sAmt > 0.004 ? (Math.random() - 0.5) * sAmt * 0.65 : 0;
    const jy = sAmt > 0.004 ? (Math.random() - 0.5) * sAmt * 0.45 : 0;
    const jz = sAmt > 0.004 ? (Math.random() - 0.5) * sAmt * 0.35 : 0;

    this.camera.position.set(this.pos.x + jx, this.pos.y + jy, this.pos.z + jz);
    this.camera.lookAt(this.look);
  }

  updateGarageOrbit(dtSec) {
    if (this.autoOrbit) {
      this.orbitYaw += dtSec * 0.28;
    }
    const r = this.orbitDist;
    const x = Math.sin(this.orbitYaw) * Math.cos(this.orbitPitch) * r;
    const y = Math.sin(this.orbitPitch) * r + 0.8;
    const z = Math.cos(this.orbitYaw) * Math.cos(this.orbitPitch) * r;
    if (Math.abs(this.camera.fov - 44) > 0.05) {
      this.camera.fov = 44;
      this.camera.updateProjectionMatrix();
    }
    this.camera.position.set(x, Math.max(0.85, y), z);
    this.camera.lookAt(0, 0.65, 0);
  }
}
