/**
 * PEYK RACING — Mobile-Optimized WebGL2 Renderer, Rich Atmospheric Softbox EnvMaps & Adaptive Quality
 */
import * as THREE from '../libs/three.module.js';

export const QUALITY_PRESETS = {
  low: { label: 'روان (گوشی ضعیف)', maxDpr: 0.78, shadows: false, shadowSize: 512, farPlane: 560, envIntensity: 0.96 },
  medium: { label: 'متعادل (پیشنهادی)', maxDpr: 0.96, shadows: false, shadowSize: 512, farPlane: 820, envIntensity: 1.22 },
  high: { label: 'بالا (گرافیک کامل)', maxDpr: 1.18, shadows: true, shadowSize: 512, farPlane: 1050, envIntensity: 1.42 }
};

export function createGameRenderer(canvas, quality = 'medium', onContextLost, onContextRestored) {
  let renderer = null;
  let backendName = 'WebGL2';
  const safeWebGl = typeof window !== 'undefined' && !!window.__peykSafeWebGl;
  const presetInit = QUALITY_PRESETS[quality] || QUALITY_PRESETS.medium;
  const wantAntialias = !safeWebGl && quality !== 'low';
  const attempts = [
    ...(wantAntialias
      ? [{ label: 'WebGL2', ctor: THREE.WebGLRenderer, opts: { canvas, antialias: true, powerPreference: 'default', preserveDrawingBuffer: false, stencil: false, failIfMajorPerformanceCaveat: false } }]
      : []),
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
  renderer.toneMappingExposure = 1.22;
  renderer.shadowMap.enabled = !safeWebGl && presetInit.shadows;
  renderer.shadowMap.type = THREE.PCFShadowMap;

  let pmrem = null;
  if (!safeWebGl) {
    try {
      pmrem = new THREE.PMREMGenerator(renderer);
    } catch {
      pmrem = null;
    }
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
    const cap = safeWebGl ? Math.min(preset.maxDpr, 0.85) : preset.maxDpr;
    const baseDpr = Math.min(window.devicePixelRatio || 1, cap);
    const finalDpr = Math.max(0.62, baseDpr * adaptiveScale);
    renderer.setPixelRatio(finalDpr);
    const { w, h } = safeSize();
    renderer.setSize(w, h, false);
  }

  function applyQuality(q) {
    currentQuality = QUALITY_PRESETS[q] ? q : 'medium';
    adaptiveScale = 1.0;
    const preset = QUALITY_PRESETS[currentQuality];
    renderer.shadowMap.enabled = !safeWebGl && preset.shadows;
    applyPixelRatio();
    return preset;
  }

  function stepAdaptiveScale(avgFps) {
    if (avgFps < 40 && adaptiveScale > 0.64) {
      adaptiveScale = Math.max(0.62, adaptiveScale - 0.10);
      applyPixelRatio();
    } else if (avgFps > 55 && adaptiveScale < 1.0) {
      adaptiveScale = Math.min(1.0, adaptiveScale + 0.05);
      applyPixelRatio();
    }
  }

  /**
   * Generates a rich automotive reflection environment cubemap with horizon band,
   * directional softbox light strips, and ground bounce so clearcoat paint gleams.
   */
  function generateEnvMap(topHex, midHex, botHex, isShowroom = false, accentHex = 0xfff5e0) {
    if (!pmrem) return null;
    try {
      const envScene = new THREE.Scene();
      envScene.background = new THREE.Color(midHex);

      // Vertex-colored dome gradient sphere (fast & immune to WebGL ShaderMaterial stalls inside PMREM)
      const domeGeo = new THREE.SphereGeometry(24, 12, 8);
      const posAttr = domeGeo.attributes.position;
      const vCols = new Float32Array(posAttr.count * 3);
      const cTop = new THREE.Color(topHex);
      const cMid = new THREE.Color(midHex);
      const cBot = new THREE.Color(botHex);
      const tmpC = new THREE.Color();
      for (let i = 0; i < posAttr.count; i++) {
        const y = posAttr.getY(i) / 24;
        if (y >= 0) {
          tmpC.copy(cMid).lerp(cTop, Math.min(1, y * 1.25));
        } else {
          tmpC.copy(cMid).lerp(cBot, Math.min(1, -y * 1.9));
        }
        vCols[i * 3] = tmpC.r;
        vCols[i * 3 + 1] = tmpC.g;
        vCols[i * 3 + 2] = tmpC.b;
      }
      domeGeo.setAttribute('color', new THREE.BufferAttribute(vCols, 3));
      const domeMat = new THREE.MeshBasicMaterial({ vertexColors: true, side: THREE.BackSide });
      envScene.add(new THREE.Mesh(domeGeo, domeMat));

      // Studio light softbox strips for crisp clearcoat specular ribbons
      const stripWhite = new THREE.MeshBasicMaterial({ color: 0xffffff, side: THREE.DoubleSide });
      const stripAccent = new THREE.MeshBasicMaterial({ color: isShowroom ? 0x38bdf8 : accentHex, side: THREE.DoubleSide });
      const stripWarm = new THREE.MeshBasicMaterial({ color: isShowroom ? 0xfbbf24 : accentHex, side: THREE.DoubleSide });

      const overheadMain = new THREE.Mesh(new THREE.PlaneGeometry(22, 3.6), stripWhite);
      overheadMain.rotation.x = Math.PI / 2;
      overheadMain.position.set(0, 11, 0);
      envScene.add(overheadMain);

      const overheadSideL = new THREE.Mesh(new THREE.PlaneGeometry(18, 1.6), stripAccent);
      overheadSideL.rotation.set(Math.PI / 2, 0.25, 0);
      overheadSideL.position.set(-7, 9.2, 0);
      envScene.add(overheadSideL);

      const overheadSideR = new THREE.Mesh(new THREE.PlaneGeometry(18, 1.6), stripWarm);
      overheadSideR.rotation.set(Math.PI / 2, -0.25, 0);
      overheadSideR.position.set(7, 9.2, 0);
      envScene.add(overheadSideR);

      const leftBox = new THREE.Mesh(new THREE.PlaneGeometry(20, 2.8), stripAccent);
      leftBox.position.set(-13, 3.8, 0);
      leftBox.rotation.y = Math.PI / 2;
      envScene.add(leftBox);

      const rightBox = new THREE.Mesh(new THREE.PlaneGeometry(20, 2.8), stripWarm);
      rightBox.position.set(13, 3.8, 0);
      rightBox.rotation.y = -Math.PI / 2;
      envScene.add(rightBox);

      const frontRim = new THREE.Mesh(new THREE.PlaneGeometry(16, 2.2), stripWhite);
      frontRim.position.set(0, 5.2, -13);
      envScene.add(frontRim);

      const rt = pmrem.fromScene(envScene, 0.032);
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

    renderer.toneMappingExposure = weather.id === 'night' ? 1.32 : (weather.id === 'sunset' ? 1.24 : 1.18);

    const envRT = generateEnvMap(weather.skyTop, weather.skyMid, weather.skyBot, false, weather.sunColor);
    if (envRT && envRT.texture) {
      scene.environment = envRT.texture;
      if ('environmentIntensity' in scene) {
        scene.environmentIntensity = weather.id === 'night' ? preset.envIntensity * 0.92 : preset.envIntensity;
      }
    }

    const hemi = new THREE.HemisphereLight(weather.skyMid, weather.skyBot, weather.ambientInt * 1.05);
    scene.add(hemi);

    const sun = new THREE.DirectionalLight(weather.sunColor, weather.sunInt * 1.08);
    if (weather.id === 'sunset') sun.position.set(140, 38, -120);
    else if (weather.id === 'night') sun.position.set(-80, 95, 60);
    else if (weather.id === 'cloudy' || weather.id === 'rain') sun.position.set(70, 120, -40);
    else sun.position.set(110, 128, -80);

    sun.castShadow = preset.shadows;
    if (preset.shadows) {
      sun.shadow.mapSize.set(preset.shadowSize, preset.shadowSize);
      const d = 34;
      sun.shadow.camera.left = -d;
      sun.shadow.camera.right = d;
      sun.shadow.camera.top = d;
      sun.shadow.camera.bottom = -d;
      sun.shadow.camera.near = 10;
      sun.shadow.camera.far = 220;
      sun.shadow.bias = -0.0008;
      if ('normalBias' in sun.shadow) sun.shadow.normalBias = 0.04;
    }
    scene.add(sun);
    scene.add(sun.target);

    // Subtle cool sky back-rim fill so shadowed sides of cars still read sharply
    const fill = new THREE.DirectionalLight(
      weather.id === 'sunset' ? 0x60a5fa : (weather.id === 'night' ? 0x38bdf8 : 0xc7e2ff),
      weather.id === 'night' ? 0.42 : 0.48
    );
    fill.position.set(-80, 40, 90);
    scene.add(fill);

    return { sun, hemi, fill, envRT };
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
      try { pmrem?.dispose(); } catch { /* noop */ }
      try { renderer.forceContextLoss?.(); } catch { /* noop */ }
      try { renderer.dispose(); } catch { /* noop */ }
    }
  };
}
