/**
 * PEYK RACING — Interactive 3D Showroom Garage & Dyno Chart Renderer
 */

import * as THREE from '../libs/three.module.js';
import { createVehicleMesh, disposeObject3D } from './vehicleMesh.js';
import {
  computeEffectiveWeightDistFront,
  computePowerKwAtRpm,
  computeTotalMassKg
} from './engineSystem.js';

let SHOWROOM_FLOOR_TEX = null;
function getShowroomFloorTexture() {
  if (SHOWROOM_FLOOR_TEX) return SHOWROOM_FLOOR_TEX;
  const size = 512;
  const c = document.createElement('canvas');
  c.width = size;
  c.height = size;
  const ctx = c.getContext('2d');
  const cx = size * 0.5;
  const cy = size * 0.5;

  // Radial studio vignette base (slate metallic concrete)
  const bg = ctx.createRadialGradient(cx, cy, size * 0.08, cx, cy, size * 0.5);
  bg.addColorStop(0, '#273449');
  bg.addColorStop(0.32, '#182233');
  bg.addColorStop(0.72, '#0f172a');
  bg.addColorStop(1, '#080c16');
  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, size, size);

  // Subtle concentric measurement rings
  ctx.strokeStyle = 'rgba(148, 163, 184, 0.14)';
  ctx.lineWidth = 1.5;
  [0.14, 0.21, 0.30, 0.40].forEach((r) => {
    ctx.beginPath();
    ctx.arc(cx, cy, size * r, 0, Math.PI * 2);
    ctx.stroke();
  });

  // Radial studio floor seams
  ctx.strokeStyle = 'rgba(148, 163, 184, 0.07)';
  ctx.lineWidth = 1;
  for (let i = 0; i < 12; i++) {
    const a = (i / 12) * Math.PI * 2;
    ctx.beginPath();
    ctx.moveTo(cx + Math.cos(a) * size * 0.14, cy + Math.sin(a) * size * 0.14);
    ctx.lineTo(cx + Math.cos(a) * size * 0.49, cy + Math.sin(a) * size * 0.49);
    ctx.stroke();
  }

  // Soft studio noise grain
  for (let i = 0; i < 2200; i++) {
    const x = Math.random() * size;
    const y = Math.random() * size;
    const alpha = Math.random() * 0.04;
    ctx.fillStyle = Math.random() > 0.5 ? `rgba(255,255,255,${alpha})` : `rgba(0,0,0,${alpha})`;
    ctx.fillRect(x, y, 2, 2);
  }

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.userData = { cached: true };
  SHOWROOM_FLOOR_TEX = tex;
  return tex;
}

export class GarageScene {
  constructor(gameRenderer, cameraCtrl) {
    this.gameRenderer = gameRenderer;
    this.cameraCtrl = cameraCtrl;
    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color(0x111a2b);
    this.scene.fog = new THREE.FogExp2(0x111a2b, 0.026);
    this.envRT = null;
    this.carMesh = null;
    this.turntable = new THREE.Group();
    this.scene.add(this.turntable);
    this._setupShowroom();
  }

  _setupShowroom() {
    // Glossy studio softbox environment reflections
    this.envRT = this.gameRenderer.generateEnvMap(0x283852, 0x475569, 0x0f172a, true);
    if (this.envRT && this.envRT.texture) {
      this.scene.environment = this.envRT.texture;
      if ('environmentIntensity' in this.scene) this.scene.environmentIntensity = 1.65;
    }

    const hemi = new THREE.HemisphereLight(0xe2e8f0, 0x1e293b, 1.25);
    this.scene.add(hemi);

    const keyLight = new THREE.DirectionalLight(0xffffff, 2.9);
    keyLight.position.set(6, 10, 6);
    keyLight.castShadow = !!this.gameRenderer.renderer.shadowMap.enabled;
    keyLight.shadow.mapSize.set(512, 512);
    keyLight.shadow.camera.left = -6;
    keyLight.shadow.camera.right = 6;
    keyLight.shadow.camera.top = 6;
    keyLight.shadow.camera.bottom = -6;
    keyLight.shadow.bias = -0.001;
    this.keyLight = keyLight;
    this.scene.add(keyLight);

    const rimLight1 = new THREE.DirectionalLight(0x38bdf8, 1.75);
    rimLight1.position.set(-8, 4, -6);
    this.scene.add(rimLight1);

    const rimLight2 = new THREE.DirectionalLight(0xfbbf24, 1.5);
    rimLight2.position.set(7, 3, -7);
    this.scene.add(rimLight2);

    // Showroom studio floor with radial polished concrete texture & subtle rings
    const floor = new THREE.Mesh(
      new THREE.CircleGeometry(28, 64),
      new THREE.MeshStandardMaterial({
        map: getShowroomFloorTexture(),
        color: 0xffffff,
        roughness: 0.28,
        metalness: 0.48
      })
    );
    floor.rotation.x = -Math.PI / 2;
    floor.receiveShadow = true;
    this.scene.add(floor);

    // Glowing turntable platform + amber/cyan ring
    const deck = new THREE.Mesh(
      new THREE.CylinderGeometry(3.5, 3.8, 0.14, 48),
      new THREE.MeshStandardMaterial({ color: 0x1e293b, roughness: 0.25, metalness: 0.72 })
    );
    deck.position.y = 0.07;
    deck.receiveShadow = true;
    this.turntable.add(deck);

    const ring = new THREE.Mesh(
      new THREE.TorusGeometry(3.52, 0.045, 8, 64),
      new THREE.MeshBasicMaterial({ color: 0xf59e0b })
    );
    ring.rotation.x = Math.PI / 2;
    ring.position.y = 0.14;
    this.turntable.add(ring);

    const outerGlowRing = new THREE.Mesh(
      new THREE.TorusGeometry(3.86, 0.025, 8, 64),
      new THREE.MeshBasicMaterial({ color: 0x38bdf8, transparent: true, opacity: 0.65 })
    );
    outerGlowRing.rotation.x = Math.PI / 2;
    outerGlowRing.position.y = 0.03;
    this.turntable.add(outerGlowRing);

    // Overhead studio light ring for realistic car paint reflections
    const lightRing = new THREE.Mesh(
      new THREE.TorusGeometry(5.5, 0.12, 8, 48),
      new THREE.MeshBasicMaterial({ color: 0xe2e8f0 })
    );
    lightRing.rotation.x = Math.PI / 2;
    lightRing.position.y = 5.4;
    this.scene.add(lightRing);
  }

  setVehicle(car, paintDef, rimDef, quality = 'high') {
    if (this.carMesh) {
      this.turntable.remove(this.carMesh.root);
      disposeObject3D(this.carMesh.root);
      this.carMesh = null;
    }
    if (this.keyLight) {
      this.keyLight.castShadow = !!this.gameRenderer.renderer.shadowMap.enabled;
    }
    const safeWebGl = typeof window !== 'undefined' && !!window.__peykSafeWebGl;
    this.carMesh = createVehicleMesh(car, paintDef, rimDef, {
      withHeadlightBeams: false,
      showcase: quality === 'high' && !safeWebGl,
      quality: safeWebGl ? 'low' : quality
    });
    this.carMesh.root.position.set(0, 0.14, 0);
    this.carMesh.headlightMat.emissiveIntensity = 2.8;
    this.carMesh.tailLightMat.emissiveIntensity = 1.9;
    this.carMesh.headlightFlares?.forEach((f) => { f.material.opacity = 0.42; });
    this.carMesh.taillightFlares?.forEach((f) => { f.material.opacity = 0.46; });
    this.turntable.add(this.carMesh.root);
  }

  updatePaint(paintDef) {
    this.carMesh?.setPaint(paintDef);
  }

  updateRim(rimDef) {
    this.carMesh?.setRim(rimDef);
  }

  suspend() {
    if (this.carMesh) {
      this.turntable.remove(this.carMesh.root);
      disposeObject3D(this.carMesh.root);
      this.carMesh = null;
    }
    if (this.envRT) {
      this.scene.environment = null;
      this.envRT.dispose();
      this.envRT = null;
    }
  }

  resume() {
    if (!this.envRT) {
      this.envRT = this.gameRenderer.generateEnvMap(0x283852, 0x475569, 0x0f172a, true);
      if (this.envRT && this.envRT.texture) {
        this.scene.environment = this.envRT.texture;
        if ('environmentIntensity' in this.scene) this.scene.environmentIntensity = 1.65;
      }
    }
  }

  render(dtSec) {
    this.cameraCtrl.updateGarageOrbit(dtSec);
    this.gameRenderer.renderer.render(this.scene, this.cameraCtrl.camera);
  }

  dispose() {
    this.suspend();
  }
}

/**
 * Draws a real live torque (Nm) & power (HP) Dyno curve on a Canvas element.
 */
export function drawDynoChart(canvas, car, engine) {
  if (!canvas || !engine) return;
  const ctx = canvas.getContext('2d');
  const w = canvas.width;
  const h = canvas.height;
  ctx.clearRect(0, 0, w, h);

  // Dark grid background
  ctx.fillStyle = 'rgba(15, 23, 42, 0.72)';
  ctx.fillRect(0, 0, w, h);

  const padL = 36, padR = 14, padT = 18, padB = 22;
  const gw = w - padL - padR;
  const gh = h - padT - padB;

  ctx.strokeStyle = 'rgba(148, 163, 184, 0.18)';
  ctx.lineWidth = 1;
  for (let i = 0; i <= 4; i++) {
    const y = padT + (gh * i) / 4;
    ctx.beginPath();
    ctx.moveTo(padL, y);
    ctx.lineTo(w - padR, y);
    ctx.stroke();
  }

  const samples = 48;
  const torques = [];
  const hps = [];
  let maxTq = 100;
  let maxHp = 100;

  for (let i = 0; i <= samples; i++) {
    const frac = i / samples;
    const rpm = Math.max(engine.idleRpm, frac * engine.redlineRpm);
    const boost = engine.turbo ? engine.turbo.maxBoostBar * Math.min(1, Math.max(0, (frac - 0.25) / 0.3)) : 0;
    const out = computePowerKwAtRpm(engine, rpm, boost);
    const hp = out.powerKw * 1.341;
    torques.push(out.torqueNm);
    hps.push(hp);
    if (out.torqueNm > maxTq) maxTq = out.torqueNm;
    if (hp > maxHp) maxHp = hp;
  }

  const yScale = Math.max(maxTq, maxHp) * 1.12;

  // Torque curve (amber)
  ctx.strokeStyle = '#f59e0b';
  ctx.lineWidth = 2.4;
  ctx.beginPath();
  for (let i = 0; i <= samples; i++) {
    const x = padL + (i / samples) * gw;
    const y = padT + gh - (torques[i] / yScale) * gh;
    if (i === 0) ctx.moveTo(x, y);
    else ctx.lineTo(x, y);
  }
  ctx.stroke();

  // Power HP curve (cyan)
  ctx.strokeStyle = '#06b6d4';
  ctx.lineWidth = 2.4;
  ctx.beginPath();
  for (let i = 0; i <= samples; i++) {
    const x = padL + (i / samples) * gw;
    const y = padT + gh - (hps[i] / yScale) * gh;
    if (i === 0) ctx.moveTo(x, y);
    else ctx.lineTo(x, y);
  }
  ctx.stroke();

  // Labels
  ctx.fillStyle = '#94a3b8';
  ctx.font = '10px sans-serif';
  ctx.textAlign = 'right';
  ctx.fillText(`${Math.round(yScale)}`, padL - 5, padT + 6);
  ctx.fillText(`${Math.round(yScale * 0.5)}`, padL - 5, padT + gh * 0.5 + 4);
  ctx.fillText('0', padL - 5, padT + gh + 2);

  ctx.textAlign = 'center';
  const redK = (engine.redlineRpm / 1000).toFixed(1);
  ctx.fillText('0', padL, h - 6);
  ctx.fillText(`${(engine.redlineRpm / 2000).toFixed(1)}k`, padL + gw * 0.5, h - 6);
  ctx.fillText(`${redK}k RPM`, padL + gw - 14, h - 6);

  // Legend
  ctx.textAlign = 'left';
  ctx.fillStyle = '#f59e0b';
  ctx.fillText(`گشتاور ${engine.maxTorqueNm} Nm`, padL + 6, padT - 4);
  ctx.fillStyle = '#06b6d4';
  ctx.fillText(`قدرت ${engine.maxHp} HP`, padL + 118, padT - 4);

  // Mass & weight badge summary helper
  const massKg = computeTotalMassKg(car, engine);
  const wFront = Math.round(computeEffectiveWeightDistFront(car, engine) * 100);
  return { massKg, wFront, wRear: 100 - wFront };
}
