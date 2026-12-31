/**
 * PEYK RACING — Mobile-Optimized WebGL2 Renderer, Automotive Studio Reflections (PMREM) & Adaptive Quality
 */

import * as THREE from '../libs/three.module.js';

export const QUALITY_PRESETS = {
  low: { label: 'روان (گوشی ضعیف)', maxDpr: 0.78, shadows: false, shadowSize: 512, farPlane: 480, envIntensity: 0.88 },
  medium: { label: 'متعادل (پیشنهادی)', maxDpr: 0.95, shadows: false, shadowSize: 512, farPlane: 720, envIntensity: 1.12 },
  high: { label: 'بالا (گرافیک کامل)', maxDpr: 1.25, shadows: true, shadowSize: 512, farPlane: 960, envIntensity: 1.30 }
};

export function createGameRenderer(canvas, quality = 'medium', onContextLost, onContextRestored) {
  let renderer = null;
  let backendName = 'WebGL2';
  const presetInit = QUALITY_PRESETS[quality] || QUALITY_PRESETS.medium;
  const attempts = [
    { label: 'WebGL2', ctor: THREE.WebGLRenderer, opts: { canvas, antialias: quality === 'high', powerPreference: 'default', preserveDrawingBuffer: false, stencil: false, failIfMajorPerformanceCaveat: false } },
    { label: 'WebGL2-safe', ctor: THREE.WebGLRenderer, opts: { canvas, antialias: false, powerPreference: 'default', preserveDrawingBuffer: false, stencil: false, failIfMajorPerformanceCaveat: false } },
    ...(typeof THREE.WebGL1Renderer === 'function'
      ? [{ label: 'WebGL1', ctor: THREE.WebGL1Renderer, opts: { canvas, antialias: false, powerPreference: 'default', preserveDrawingBuffer: false, stencil: false, failIfMajorPerformanceCaveat: false } }]
      : [])
  ];

  let lastErr = null;
  for (const attempt of attempts) {
    try {
      renderer = new attempt.ctor(attempt.opts);
      backendName = attempt.label.startsWith('WebGL2') ? 'WebGL2' : 'WebGL1';
      break;
    } catch (err) {
      lastErr = err;
    }
  }
  if (!renderer) {
    throw new Error(`موتور گرافیکی سه‌بعدی (WebGL) در این دستگاه در دسترس نیست: ${lastErr?.message || lastErr}`);
  }

  try {
    if (typeof window !== 'undefined') window.__peykActiveBackend = backendName;
  } catch { /* noop */ }

  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.16;
  renderer.shadowMap.enabled = presetInit.shadows;
  renderer.shadowMap.type = THREE.PCFShadowMap; // faster than PCFSoftShadowMap on mobile GPUs

  let pmrem = null;
  try {
    pmrem = new THREE.PMREMGenerator(renderer);
  } catch {
    pmrem = null;
  }

  let currentQuality = quality;
  let adaptiveScale = 1.0;

  const onLost = (e) => {
    e.preventDefault();
    onContextLost?.();
  };
  const onRestored = () => {
    onContextRestored?.();
  };
  canvas.addEventListener('webglcontextlost', onLost, false);
  canvas.addEventListener('webglcontextrestored', onRestored, false);

  function safeSize() {
    const w = Math.max(1, window.innerWidth || canvas.clientWidth || 1280);
    const h = Math.max(1, window.innerHeight || canvas.clientHeight || 720);
    return { w, h };
  }

  function applyPixelRatio() {
    const preset = QUALITY_PRESETS[currentQuality] || QUALITY_PRESETS.medium;
    const baseDpr = Math.min(window.devicePixelRatio || 1, preset.maxDpr);
    const finalDpr = Math.max(0.60, baseDpr * adaptiveScale);
    renderer.setPixelRatio(finalDpr);
    const { w, h } = safeSize();
    renderer.setSize(w, h, false);
  }

  function applyQuality(q) {
    currentQuality = QUALITY_PRESETS[q] ? q : 'medium';
    adaptiveScale = 1.0;
    const preset = QUALITY_PRESETS[currentQuality];
    renderer.shadowMap.enabled = preset.shadows;
    applyPixelRatio();
    return preset;
  }

  function stepAdaptiveScale(avgFps) {
    if (avgFps < 42 && adaptiveScale > 0.64) {
      adaptiveScale = Math.max(0.62, adaptiveScale - 0.12);
      applyPixelRatio();
    } else if (avgFps > 56 && adaptiveScale < 1.0) {
      adaptiveScale = Math.min(1.0, adaptiveScale + 0.06);
      applyPixelRatio();
    }
  }

  /**
   * Builds a crisp automotive studio softbox environment cubemap using basic geometry
   * (zero custom GLSL pow() bugs — renders glossy car paint reflections cleanly on every GPU!).
   */
  function generateEnvMap(topHex, midHex, botHex, isShowroom = false) {
    if (!pmrem) return null;
    try {
      const envScene = new THREE.Scene();
      envScene.background = new THREE.Color(midHex);

      // Upper & lower hemisphere tint domes
      const topCap = new THREE.Mesh(
        new THREE.PlaneGeometry(36, 36),
        new THREE.MeshBasicMaterial({ color: topHex, side: THREE.DoubleSide })
      );
      topCap.rotation.x = Math.PI / 2;
      topCap.position.y = 10;
      envScene.add(topCap);

      const botCap = new THREE.Mesh(
        new THREE.PlaneGeometry(36, 36),
        new THREE.MeshBasicMaterial({ color: botHex, side: THREE.DoubleSide })
      );
      botCap.rotation.x = -Math.PI / 2;
      botCap.position.y = -8;
      envScene.add(botCap);

      // Bright studio light softbox strips for dramatic glossy clearcoat highlights on curves!
      const stripWhite = new THREE.MeshBasicMaterial({ color: 0xffffff, side: THREE.DoubleSide });
      const stripCyan = new THREE.MeshBasicMaterial({ color: 0xbae6fd, side: THREE.DoubleSide });
      const stripWarm = new THREE.MeshBasicMaterial({ color: 0xfde68a, side: THREE.DoubleSide });

      const overhead = new THREE.Mesh(new THREE.PlaneGeometry(18, 3.2), stripWhite);
      overhead.rotation.x = Math.PI / 2;
      overhead.position.set(0, 8.5, 0);
      envScene.add(overhead);

      const leftBox = new THREE.Mesh(new THREE.PlaneGeometry(16, 2.2), isShowroom ? stripCyan : stripWhite);
      leftBox.position.set(-10, 3.5, 0);
      leftBox.rotation.y = Math.PI / 2;
      envScene.add(leftBox);

      const rightBox = new THREE.Mesh(new THREE.PlaneGeometry(16, 2.2), isShowroom ? stripWarm : stripWhite);
      rightBox.position.set(10, 3.5, 0);
      rightBox.rotation.y = -Math.PI / 2;
      envScene.add(rightBox);

      const frontRim = new THREE.Mesh(new THREE.PlaneGeometry(14, 1.8), stripWhite);
      frontRim.position.set(0, 4.5, -10);
      envScene.add(frontRim);

      const rt = pmrem.fromScene(envScene, 0.035);
      envScene.traverse((o) => {
        if (o.geometry) o.geometry.dispose();
        if (o.material) o.material.dispose();
      });
      return rt;
    } catch {
      return null;
    }
  }

  function applyWeatherLighting(scene, weather, qualityKey) {
    const preset = QUALITY_PRESETS[qualityKey] || QUALITY_PRESETS.medium;
    scene.fog = new THREE.FogExp2(weather.fogColor, weather.fogDensity);
    scene.background = new THREE.Color(weather.fogColor);

    const envRT = generateEnvMap(weather.skyTop, weather.skyMid, weather.skyBot, false);
    if (envRT && envRT.texture) {
      scene.environment = envRT.texture;
      if ('environmentIntensity' in scene) {
        scene.environmentIntensity = preset.envIntensity;
      }
    }

    const hemi = new THREE.HemisphereLight(weather.skyMid, weather.fogColor, weather.ambientInt);
    scene.add(hemi);

    const sun = new THREE.DirectionalLight(weather.sunColor, weather.sunInt);
    if (weather.id === 'sunset') sun.position.set(140, 46, -120);
    else if (weather.id === 'night') sun.position.set(-80, 95, 60);
    else sun.position.set(90, 140, -60);

    sun.castShadow = preset.shadows;
    if (preset.shadows) {
      sun.shadow.mapSize.set(preset.shadowSize, preset.shadowSize);
      const d = 38;
      sun.shadow.camera.left = -d;
      sun.shadow.camera.right = d;
      sun.shadow.camera.top = d;
      sun.shadow.camera.bottom = -d;
      sun.shadow.camera.near = 10;
      sun.shadow.camera.far = 210;
      sun.shadow.bias = -0.0012;
    }
    scene.add(sun);
    scene.add(sun.target);

    return { sun, hemi, envRT };
  }

  function resize(camera) {
    const { w, h } = safeSize();
    renderer.setSize(w, h, false);
    if (camera) {
      camera.aspect = w / h;
      camera.updateProjectionMatrix();
    }
  }

  applyQuality(quality);

  return {
    renderer,
    backendName,
    applyQuality,
    stepAdaptiveScale,
    generateEnvMap,
    applyWeatherLighting,
    resize,
    dispose() {
      canvas.removeEventListener('webglcontextlost', onLost);
      canvas.removeEventListener('webglcontextrestored', onRestored);
      pmrem?.dispose();
      renderer.dispose();
    }
  };
}
