/**
 * PEYK RACING — Rich 3D Track & Environment Builder
 *
 * Builds:
 *  - Procedural PBR CanvasTextures (asphalt, wet asphalt, dirt, grass/sand, start banner, building windows)
 *  - Continuous 3D ribbon road + shoulders + racing kerbs + guardrails + dashed markings
 *  - Arched tunnels with ceiling lamps & bridges with piers
 *  - Sculpted terrain / mountains / dunes + coastal sea plane
 *  - InstancedMesh props (trees, palms, rocks, skyscrapers, neon billboards, streetlights)
 *  - Custom GLSL atmospheric sky dome
 *  - Dynamic particle systems (rain streaks, tire smoke / desert dust, collision sparks)
 */

import * as THREE from '../libs/three.module.js';

const ENV_TEX_CACHE = {
  road: {},
  rough: {},
  checkered: null,
  building: {}
};

function makeRoadTexture(surface) {
  if (ENV_TEX_CACHE.road[surface]) return ENV_TEX_CACHE.road[surface];
  const c = document.createElement('canvas');
  c.width = 512;
  c.height = 512;
  const ctx = c.getContext('2d');

  // Base road color
  const isDirt = surface === 'dirt';
  const isWet = surface === 'wet_asphalt';
  ctx.fillStyle = isDirt ? '#9b744c' : (isWet ? '#1c2028' : '#2a2e35');
  ctx.fillRect(0, 0, 512, 512);

  // Micro aggregate noise for realism (tuned for fast mobile startup)
  for (let i = 0; i < 2200; i++) {
    const x = Math.random() * 512;
    const y = Math.random() * 512;
    const v = Math.random();
    if (isDirt) {
      ctx.fillStyle = v > 0.5 ? 'rgba(185,140,95,0.22)' : 'rgba(85,55,30,0.25)';
    } else {
      ctx.fillStyle = v > 0.5 ? 'rgba(255,255,255,0.055)' : 'rgba(0,0,0,0.12)';
    }
    ctx.fillRect(x, y, 2 + Math.random() * 2, 2 + Math.random() * 2);
  }

  // Tire groove darkening
  const grooveGrad = ctx.createLinearGradient(0, 0, 512, 0);
  grooveGrad.addColorStop(0.0, 'rgba(0,0,0,0.22)');
  grooveGrad.addColorStop(0.28, 'rgba(0,0,0,0.16)');
  grooveGrad.addColorStop(0.5, 'rgba(0,0,0,0.0)');
  grooveGrad.addColorStop(0.72, 'rgba(0,0,0,0.16)');
  grooveGrad.addColorStop(1.0, 'rgba(0,0,0,0.22)');
  ctx.fillStyle = grooveGrad;
  ctx.fillRect(0, 0, 512, 512);

  if (!isDirt) {
    // Solid white edge lines
    ctx.fillStyle = 'rgba(241, 245, 249, 0.85)';
    ctx.fillRect(18, 0, 12, 512);
    ctx.fillRect(482, 0, 12, 512);

    // Dashed center line
    ctx.fillStyle = isWet ? 'rgba(250, 204, 21, 0.82)' : 'rgba(248, 250, 252, 0.78)';
    for (let y = 20; y < 512; y += 128) {
      ctx.fillRect(250, y, 12, 68);
    }
  } else {
    // Tire ruts on desert rally track
    ctx.fillStyle = 'rgba(110, 74, 42, 0.35)';
    ctx.fillRect(110, 0, 44, 512);
    ctx.fillRect(358, 0, 44, 512);
  }

  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.ClampToEdgeWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.anisotropy = 4;
  tex.userData = { cached: true };
  ENV_TEX_CACHE.road[surface] = tex;
  return tex;
}

function makeRoadRoughnessTexture(surface) {
  if (ENV_TEX_CACHE.rough[surface]) return ENV_TEX_CACHE.rough[surface];
  const c = document.createElement('canvas');
  c.width = 256;
  c.height = 256;
  const ctx = c.getContext('2d');
  const isWet = surface === 'wet_asphalt';
  ctx.fillStyle = isWet ? '#666666' : (surface === 'dirt' ? '#e8e8e8' : '#c8c8c8');
  ctx.fillRect(0, 0, 256, 256);

  if (isWet) {
    // Puddles (glossy dark spots)
    for (let i = 0; i < 24; i++) {
      const rx = Math.random() * 256;
      const ry = Math.random() * 256;
      const rad = 14 + Math.random() * 34;
      const g = ctx.createRadialGradient(rx, ry, 2, rx, ry, rad);
      g.addColorStop(0, 'rgba(18,18,18,0.85)');
      g.addColorStop(1, 'rgba(102,102,102,0)');
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(rx, ry, rad, 0, Math.PI * 2);
      ctx.fill();
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.userData = { cached: true };
  ENV_TEX_CACHE.rough[surface] = tex;
  return tex;
}

function makeCheckeredTexture() {
  if (ENV_TEX_CACHE.checkered) return ENV_TEX_CACHE.checkered;
  const c = document.createElement('canvas');
  c.width = 256;
  c.height = 64;
  const ctx = c.getContext('2d');
  const sq = 16;
  for (let y = 0; y < 64; y += sq) {
    for (let x = 0; x < 256; x += sq) {
      ctx.fillStyle = ((x / sq + y / sq) % 2 === 0) ? '#f8fafc' : '#0f172a';
      ctx.fillRect(x, y, sq, sq);
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.userData = { cached: true };
  ENV_TEX_CACHE.checkered = tex;
  return tex;
}

function makeBuildingTexture(accentColor) {
  if (ENV_TEX_CACHE.building[accentColor]) return ENV_TEX_CACHE.building[accentColor];
  const c = document.createElement('canvas');
  c.width = 128;
  c.height = 256;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#111827';
  ctx.fillRect(0, 0, 128, 256);

  for (let y = 8; y < 248; y += 16) {
    for (let x = 8; x < 120; x += 18) {
      const lit = Math.random() > 0.36;
      if (lit) {
        ctx.fillStyle = Math.random() > 0.78 ? accentColor : (Math.random() > 0.5 ? '#fde68a' : '#bae6fd');
        ctx.fillRect(x, y, 10, 9);
      } else {
        ctx.fillStyle = '#1f2937';
        ctx.fillRect(x, y, 10, 9);
      }
    }
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.userData = { cached: true };
  ENV_TEX_CACHE.building[accentColor] = tex;
  return tex;
}

function fastClosestSample(samples, x, z) {
  const n = samples.length;
  const stride = 4;
  let bestIdx = 0;
  let bestSq = Infinity;
  for (let i = 0; i < n; i += stride) {
    const s = samples[i];
    const dx = x - s.x;
    const dz = z - s.z;
    const d2 = dx * dx + dz * dz;
    if (d2 < bestSq) {
      bestSq = d2;
      bestIdx = i;
    }
  }
  const coarse = bestIdx;
  for (let k = -6; k <= 6; k++) {
    const idx = ((coarse + k) % n + n) % n;
    const s = samples[idx];
    const dx = x - s.x;
    const dz = z - s.z;
    const d2 = dx * dx + dz * dz;
    if (d2 < bestSq) {
      bestSq = d2;
      bestIdx = idx;
    }
  }
  const sample = samples[bestIdx];
  return { idx: bestIdx, sample, y: sample.y, distSq: bestSq };
}

export function buildSkyDome(weather) {
  const geo = new THREE.SphereGeometry(900, 24, 16);
  const mat = new THREE.ShaderMaterial({
    side: THREE.BackSide,
    depthWrite: false,
    uniforms: {
      topColor: { value: new THREE.Color(weather.skyTop) },
      midColor: { value: new THREE.Color(weather.skyMid) },
      botColor: { value: new THREE.Color(weather.skyBot) }
    },
    vertexShader: `
      varying vec3 vWorldPos;
      void main() {
        vec4 wp = modelMatrix * vec4(position, 1.0);
        vWorldPos = wp.xyz;
        gl_Position = projectionMatrix * viewMatrix * wp;
      }
    `,
    fragmentShader: `
      precision mediump float;
      uniform vec3 topColor;
      uniform vec3 midColor;
      uniform vec3 botColor;
      varying vec3 vWorldPos;
      void main() {
        float h = normalize(vWorldPos).y;
        float tTop = pow(max(h, 0.0001), 0.7);
        vec3 col = h >= 0.0
          ? mix(midColor, topColor, clamp(tTop, 0.0, 1.0))
          : mix(midColor, botColor, clamp(-h * 2.5, 0.0, 1.0));
        gl_FragColor = vec4(col, 1.0);
      }
    `
  });
  return new THREE.Mesh(geo, mat);
}

function buildRibbon(samples, offsetLeft, offsetRight, yOffset, uRepeatLen, closed = true) {
  const n = samples.length;
  const count = closed ? n + 1 : n;
  const positions = new Float32Array(count * 2 * 3);
  const uvs = new Float32Array(count * 2 * 2);
  const indices = [];

  for (let i = 0; i < count; i++) {
    const s = samples[i % n];
    const vCoord = (i / n) * uRepeatLen;
    const lx = s.x + s.rx * offsetLeft;
    const lz = s.z + s.rz * offsetLeft;
    const rx = s.x + s.rx * offsetRight;
    const rz = s.z + s.rz * offsetRight;

    const pBase = i * 6;
    positions[pBase] = lx;
    positions[pBase + 1] = s.y + yOffset;
    positions[pBase + 2] = lz;
    positions[pBase + 3] = rx;
    positions[pBase + 4] = s.y + yOffset;
    positions[pBase + 5] = rz;

    const uvBase = i * 4;
    uvs[uvBase] = 0;
    uvs[uvBase + 1] = vCoord;
    uvs[uvBase + 2] = 1;
    uvs[uvBase + 3] = vCoord;

    if (i < count - 1) {
      const a = i * 2;
      const b = a + 1;
      const c = a + 2;
      const d = a + 3;
      indices.push(a, b, c, b, d, c);
    }
  }

  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
  geo.setAttribute('uv', new THREE.BufferAttribute(uvs, 2));
  geo.setIndex(indices);
  geo.computeVertexNormals();
  return geo;
}

export function buildTrackEnvironment(track, weather, quality = 'medium') {
  const group = new THREE.Group();
  const samples = track.samples;
  const n = samples.length;
  const halfRoad = track.halfRoad;
  const maxWall = track.maxWallOffset;
  const texRepeat = Math.max(12, Math.round(track.totalLength / 26));

  // 1) Main road ribbon
  const roadTex = makeRoadTexture(track.surface);
  const roughTex = makeRoadRoughnessTexture(track.surface);
  const roadMat = new THREE.MeshStandardMaterial({
    map: roadTex,
    roughnessMap: roughTex,
    roughness: weather.rainIntensity > 0 ? 0.35 : (track.surface === 'wet_asphalt' ? 0.42 : 0.92),
    metalness: weather.rainIntensity > 0 || track.surface === 'wet_asphalt' ? 0.25 : 0.05
  });
  const roadMesh = new THREE.Mesh(buildRibbon(samples, -halfRoad, halfRoad, 0.02, texRepeat), roadMat);
  roadMesh.receiveShadow = true;
  group.add(roadMesh);

  // 2) Shoulders
  const shoulderColor = track.id === 'desert_rally' ? 0xa3784e : (track.id === 'coastal' ? 0xc2b280 : (track.id === 'city_night' ? 0x262c36 : 0x52525b));
  const shoulderMat = new THREE.MeshStandardMaterial({ color: shoulderColor, roughness: 0.95, metalness: 0.04 });
  const shL = new THREE.Mesh(buildRibbon(samples, -maxWall, -halfRoad, -0.02, texRepeat), shoulderMat);
  const shR = new THREE.Mesh(buildRibbon(samples, halfRoad, maxWall, -0.02, texRepeat), shoulderMat);
  shL.receiveShadow = true;
  shR.receiveShadow = true;
  group.add(shL, shR);

  // 3) Checkered start/finish line + grand gantry
  const s0 = samples[0];
  const startLine = new THREE.Mesh(
    new THREE.PlaneGeometry(track.roadWidth, 3.2),
    new THREE.MeshBasicMaterial({ map: makeCheckeredTexture(), polygonOffset: true, polygonOffsetFactor: -2 })
  );
  startLine.rotation.x = -Math.PI / 2;
  startLine.rotation.z = s0.yaw;
  startLine.position.set(s0.x, s0.y + 0.06, s0.z);
  group.add(startLine);

  const gantryGroup = new THREE.Group();
  gantryGroup.position.set(s0.x, s0.y, s0.z);
  gantryGroup.rotation.y = s0.yaw;
  const gantryMat = new THREE.MeshStandardMaterial({ color: 0x1e293b, metalness: 0.7, roughness: 0.3 });
  [-1, 1].forEach((side) => {
    const pillar = new THREE.Mesh(new THREE.BoxGeometry(0.9, 8.8, 0.9), gantryMat);
    pillar.position.set(side * (halfRoad + 1.4), 4.4, 0);
    pillar.castShadow = true;
    gantryGroup.add(pillar);
  });
  const crossbar = new THREE.Mesh(new THREE.BoxGeometry(track.roadWidth + 3.8, 1.8, 0.8), gantryMat);
  crossbar.position.set(0, 8.2, 0);
  gantryGroup.add(crossbar);
  const ledMat = new THREE.MeshBasicMaterial({ color: 0xf59e0b });
  const ledStrip = new THREE.Mesh(new THREE.BoxGeometry(track.roadWidth + 2.2, 0.32, 0.86), ledMat);
  ledStrip.position.set(0, 7.6, 0);
  gantryGroup.add(ledStrip);
  group.add(gantryGroup);

  // 4) Guardrails & Racing Kerbs on curves (instanced for high FPS)
  const railGeo = new THREE.BoxGeometry(0.32, 0.85, track.segArc * 1.15);
  const railMat = new THREE.MeshStandardMaterial({
    color: track.id === 'city_night' ? 0x64748b : 0xcbd5e1,
    metalness: 0.68,
    roughness: 0.34
  });
  const railMesh = new THREE.InstancedMesh(railGeo, railMat, n * 2);
  const kerbGeo = new THREE.BoxGeometry(0.95, 0.14, track.segArc * 1.05);
  const kerbMat = new THREE.MeshStandardMaterial({ color: 0xe2e8f0, roughness: 0.7 });
  const kerbMesh = new THREE.InstancedMesh(kerbGeo, kerbMat, n * 2);
  const dummy = new THREE.Object3D();
  const cRed = new THREE.Color(0xdc2626);
  const cWhite = new THREE.Color(0xf8fafc);
  let rIdx = 0, kIdx = 0;

  for (let i = 0; i < n; i++) {
    const s = samples[i];
    const isCurve = Math.abs(s.curvature) > 0.0045;
    [-1, 1].forEach((side) => {
      dummy.position.set(s.x + s.rx * side * (maxWall + 0.18), s.y + 0.42, s.z + s.rz * side * (maxWall + 0.18));
      dummy.rotation.set(s.pitch, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      railMesh.setMatrixAt(rIdx++, dummy.matrix);

      if (isCurve && track.surface !== 'dirt') {
        dummy.position.set(s.x + s.rx * side * (halfRoad + 0.42), s.y + 0.05, s.z + s.rz * side * (halfRoad + 0.42));
        dummy.scale.set(1, 1, 1);
        dummy.updateMatrix();
        kerbMesh.setMatrixAt(kIdx, dummy.matrix);
        kerbMesh.setColorAt(kIdx, i % 2 === 0 ? cRed : cWhite);
        kIdx++;
      }
    });
  }
  railMesh.count = rIdx;
  railMesh.instanceMatrix.needsUpdate = true;
  group.add(railMesh);
  if (kIdx > 0) {
    kerbMesh.count = kIdx;
    kerbMesh.instanceMatrix.needsUpdate = true;
    if (kerbMesh.instanceColor) kerbMesh.instanceColor.needsUpdate = true;
    group.add(kerbMesh);
  } else {
    kerbGeo.dispose();
    kerbMat.dispose();
  }

  // 5) Tunnels (arched portal + overhead warm sodium lamps — instanced for mobile FPS)
  const tunnelIndices = [];
  const bridgeIndices = [];
  for (let i = 0; i < n; i++) {
    if (samples[i].isTunnel) tunnelIndices.push(i);
    if (samples[i].isBridge) bridgeIndices.push(i);
  }

  if (tunnelIndices.length > 0) {
    const tunnelMat = new THREE.MeshStandardMaterial({ color: 0x334155, roughness: 0.9, side: THREE.DoubleSide });
    const tunnelArchGeo = new THREE.CylinderGeometry(maxWall + 0.8, maxWall + 0.8, track.segArc * 1.18, 12, 1, true, 0, Math.PI);
    tunnelArchGeo.rotateZ(Math.PI / 2);
    tunnelArchGeo.rotateY(Math.PI / 2);
    const arches = new THREE.InstancedMesh(tunnelArchGeo, tunnelMat, tunnelIndices.length);

    const lampIndices = tunnelIndices.filter((i) => i % 3 === 0);
    for (let k = 0; k < tunnelIndices.length; k++) {
      const s = samples[tunnelIndices[k]];
      dummy.position.set(s.x, s.y - 0.5, s.z);
      dummy.rotation.set(s.pitch, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      arches.setMatrixAt(k, dummy.matrix);
    }
    arches.count = tunnelIndices.length;
    arches.instanceMatrix.needsUpdate = true;
    group.add(arches);

    if (lampIndices.length > 0) {
      const lampGeo = new THREE.BoxGeometry(2.6, 0.25, 1.0);
      const lampMat = new THREE.MeshBasicMaterial({ color: 0xfde68a });
      const lamps = new THREE.InstancedMesh(lampGeo, lampMat, lampIndices.length);
      for (let k = 0; k < lampIndices.length; k++) {
        const s = samples[lampIndices[k]];
        dummy.position.set(s.x, s.y + maxWall - 0.9, s.z);
        dummy.rotation.set(s.pitch, s.yaw, 0);
        dummy.scale.set(1, 1, 1);
        dummy.updateMatrix();
        lamps.setMatrixAt(k, dummy.matrix);
      }
      lamps.count = lampIndices.length;
      lamps.instanceMatrix.needsUpdate = true;
      group.add(lamps);
    }
  }

  // 6) Bridge deck skirts & tall support piers (instanced for mobile FPS)
  if (bridgeIndices.length > 0) {
    const concreteMat = new THREE.MeshStandardMaterial({ color: 0x64748b, roughness: 0.85 });
    const deckGeo = new THREE.BoxGeometry(track.roadWidth + track.shoulderWidth * 2, 0.9, track.segArc * 1.1);
    const decks = new THREE.InstancedMesh(deckGeo, concreteMat, bridgeIndices.length);
    for (let k = 0; k < bridgeIndices.length; k++) {
      const s = samples[bridgeIndices[k]];
      dummy.position.set(s.x, s.y - 0.48, s.z);
      dummy.rotation.set(s.pitch, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      decks.setMatrixAt(k, dummy.matrix);
    }
    decks.count = bridgeIndices.length;
    decks.instanceMatrix.needsUpdate = true;
    group.add(decks);

    const pierIndices = bridgeIndices.filter((i) => i % 4 === 0);
    if (pierIndices.length > 0) {
      const pierGeo = new THREE.BoxGeometry(track.roadWidth * 0.72, 1, 2.2);
      const piers = new THREE.InstancedMesh(pierGeo, concreteMat, pierIndices.length);
      for (let k = 0; k < pierIndices.length; k++) {
        const s = samples[pierIndices[k]];
        const pierH = Math.max(8, s.y + 14);
        dummy.position.set(s.x, s.y - pierH * 0.5 - 0.2, s.z);
        dummy.rotation.set(0, s.yaw, 0);
        dummy.scale.set(1, pierH, 1);
        dummy.updateMatrix();
        piers.setMatrixAt(k, dummy.matrix);
      }
      piers.count = pierIndices.length;
      piers.instanceMatrix.needsUpdate = true;
      group.add(piers);
    }
  }

  // 7) Sculpted Terrain Mesh outside road corridor (fast coarse-to-fine track lookup)
  const terrainRes = quality === 'low' ? 28 : (quality === 'high' ? 54 : 40);
  const terrainSize = 1150;
  const terrainGeo = new THREE.PlaneGeometry(terrainSize, terrainSize, terrainRes, terrainRes);
  terrainGeo.rotateX(-Math.PI / 2);
  const posAttr = terrainGeo.attributes.position;
  for (let i = 0; i < posAttr.count; i++) {
    const vx = posAttr.getX(i) + 120;
    const vz = posAttr.getZ(i) - 20;
    posAttr.setX(i, vx);
    posAttr.setZ(i, vz);
    const closest = fastClosestSample(samples, vx, vz);
    const dist = Math.sqrt(closest.distSq);
    const roadClear = maxWall + 5;
    let h = closest.y - 1.4;
    if (track.id === 'mountain') {
      const hill = (Math.sin(vx * 0.011) * Math.cos(vz * 0.010) + Math.sin((vx + vz) * 0.006)) * 34 + 12;
      const mountainWall = Math.max(0, (dist - roadClear) / 140);
      h = dist < roadClear ? closest.y - 1.6 : closest.y - 1.6 + Math.min(110, hill * mountainWall + mountainWall * mountainWall * 42);
      if (closest.sample.isBridge && dist < 55) h = closest.y - 14;
    } else if (track.id === 'coastal') {
      if (dist < roadClear) {
        h = closest.y - 1.2;
      } else if (vx > 200 || vz < -220) {
        h = -5.5; // ocean basin
      } else {
        h = closest.y - 0.8 + Math.min(28, Math.pow(Math.max(0, (dist - roadClear) / 90), 1.3) * 18);
      }
      if (closest.sample.isBridge && dist < 40) h = -6.0;
    } else if (track.id === 'desert_rally') {
      const dune = (Math.sin(vx * 0.014) * Math.cos(vz * 0.013) + Math.sin(vx * 0.025 + vz * 0.01) * 0.5) * 20;
      const blend = Math.min(1, Math.max(0, (dist - roadClear) / 48));
      h = closest.y - 1.2 + dune * blend;
    } else {
      // city_night flat asphalt urban floor
      h = -0.35;
    }
    posAttr.setY(i, h);
  }
  terrainGeo.computeVertexNormals();

  const groundColor = track.id === 'mountain' ? 0x3b5933 : (track.id === 'desert_rally' ? 0xc29258 : (track.id === 'coastal' ? 0xc8b580 : 0x18202c));
  const terrainMat = new THREE.MeshStandardMaterial({ color: groundColor, roughness: 0.96, metalness: 0.02 });
  const terrainMesh = new THREE.Mesh(terrainGeo, terrainMat);
  terrainMesh.receiveShadow = true;
  group.add(terrainMesh);

  // Coastal ocean water plane
  if (track.waterLevel !== null) {
    const waterGeo = new THREE.PlaneGeometry(1800, 1800);
    waterGeo.rotateX(-Math.PI / 2);
    const waterMat = new THREE.MeshStandardMaterial({
      color: weather.id === 'sunset' ? 0x1d4e68 : (weather.id === 'night' ? 0x09192b : 0x0e7490),
      roughness: 0.16,
      metalness: 0.72,
      transparent: true,
      opacity: 0.88
    });
    const water = new THREE.Mesh(waterGeo, waterMat);
    water.position.y = track.waterLevel;
    group.add(water);
  }

  // 8) Track-themed Instanced Props (Trees / Palms / Rocks / Buildings / Streetlights)
  const propBudget = quality === 'low' ? 0.45 : (quality === 'high' ? 1.05 : 0.72);
  const seedRand = (() => {
    let s = track.id.length * 1337 + 42;
    return () => { s = (s * 16807) % 2147483647; return (s - 1) / 2147483646; };
  })();

  if (track.id === 'mountain' || track.id === 'coastal') {
    const treeCount = Math.floor(210 * propBudget);
    const trunkGeo = new THREE.CylinderGeometry(0.32, 0.55, track.id === 'coastal' ? 8.5 : 5.5, 6);
    const trunkMat = new THREE.MeshStandardMaterial({ color: 0x5c4033, roughness: 0.95 });
    const crownGeo = track.id === 'coastal'
      ? new THREE.DodecahedronGeometry(3.2, 0)
      : new THREE.ConeGeometry(3.4, 10.5, 7);
    const crownMat = new THREE.MeshStandardMaterial({ color: track.id === 'coastal' ? 0x2f855a : 0x1f4d2b, roughness: 0.88 });

    const trunks = new THREE.InstancedMesh(trunkGeo, trunkMat, treeCount);
    const crowns = new THREE.InstancedMesh(crownGeo, crownMat, treeCount);
    let placed = 0;
    for (let i = 0; i < treeCount * 2 && placed < treeCount; i++) {
      const s = samples[Math.floor(seedRand() * n)];
      if (s.isBridge || s.isTunnel) continue;
      const side = seedRand() > 0.5 ? 1 : -1;
      const dist = maxWall + 5 + seedRand() * 58;
      const px = s.x + s.rx * side * dist;
      const pz = s.z + s.rz * side * dist;
      if (track.id === 'coastal' && (px > 200 || pz < -220)) continue;
      const scale = 0.72 + seedRand() * 0.95;
      const py = s.y - 0.8;

      dummy.position.set(px, py + (track.id === 'coastal' ? 4.2 : 2.6) * scale, pz);
      dummy.rotation.set(0, seedRand() * Math.PI * 2, 0);
      dummy.scale.setScalar(scale);
      dummy.updateMatrix();
      trunks.setMatrixAt(placed, dummy.matrix);

      dummy.position.set(px, py + (track.id === 'coastal' ? 8.4 : 7.8) * scale, pz);
      dummy.scale.set(scale, scale * (track.id === 'coastal' ? 0.45 : 1.0), scale);
      dummy.updateMatrix();
      crowns.setMatrixAt(placed, dummy.matrix);
      placed++;
    }
    trunks.count = placed;
    crowns.count = placed;
    trunks.instanceMatrix.needsUpdate = true;
    crowns.instanceMatrix.needsUpdate = true;
    group.add(trunks, crowns);
  }

  if (track.id === 'desert_rally' || track.id === 'mountain') {
    const rockCount = Math.floor(110 * propBudget);
    const rockGeo = new THREE.DodecahedronGeometry(2.6, 0);
    const rockMat = new THREE.MeshStandardMaterial({
      color: track.id === 'desert_rally' ? 0x9c6e44 : 0x64748b,
      roughness: 0.92
    });
    const rocks = new THREE.InstancedMesh(rockGeo, rockMat, rockCount);
    let rPlaced = 0;
    for (let i = 0; i < rockCount * 2 && rPlaced < rockCount; i++) {
      const s = samples[Math.floor(seedRand() * n)];
      if (s.isTunnel || s.isBridge) continue;
      const side = seedRand() > 0.5 ? 1 : -1;
      const dist = maxWall + 4 + seedRand() * 48;
      dummy.position.set(s.x + s.rx * side * dist, s.y - 0.5, s.z + s.rz * side * dist);
      dummy.rotation.set(seedRand(), seedRand(), seedRand());
      dummy.scale.set(0.6 + seedRand() * 2.2, 0.5 + seedRand() * 1.6, 0.6 + seedRand() * 2.0);
      dummy.updateMatrix();
      rocks.setMatrixAt(rPlaced++, dummy.matrix);
    }
    rocks.count = rPlaced;
    rocks.instanceMatrix.needsUpdate = true;
    group.add(rocks);
  }

  if (track.id === 'city_night') {
    // Skyscrapers with lit window textures + neon edge billboards
    const bCount = Math.floor(96 * propBudget);
    const bGeo = new THREE.BoxGeometry(1, 1, 1);
    const bMat = new THREE.MeshStandardMaterial({
      map: makeBuildingTexture('#a855f7'),
      emissiveMap: makeBuildingTexture('#38bdf8'),
      emissive: new THREE.Color(0xffffff),
      emissiveIntensity: 0.55,
      roughness: 0.45,
      metalness: 0.35
    });
    const buildings = new THREE.InstancedMesh(bGeo, bMat, bCount);
    let placed = 0;
    for (let i = 0; i < bCount * 3 && placed < bCount; i++) {
      const s = samples[Math.floor(seedRand() * n)];
      if (s.isTunnel) continue;
      const side = seedRand() > 0.5 ? 1 : -1;
      const dist = maxWall + 14 + seedRand() * 55;
      const bx = s.x + s.rx * side * dist;
      const bz = s.z + s.rz * side * dist;
      // Ensure building doesn't collide with another track segment
      const check = fastClosestSample(samples, bx, bz);
      if (check.distSq < (maxWall + 10) * (maxWall + 10)) continue;
      const w = 12 + seedRand() * 18;
      const d = 12 + seedRand() * 18;
      const h = 24 + seedRand() * 68;
      dummy.position.set(bx, h * 0.5 - 0.5, bz);
      dummy.rotation.set(0, s.yaw, 0);
      dummy.scale.set(w, h, d);
      dummy.updateMatrix();
      buildings.setMatrixAt(placed++, dummy.matrix);
    }
    buildings.count = placed;
    buildings.instanceMatrix.needsUpdate = true;
    group.add(buildings);
  }

  // Streetlights (visible on city_night, coastal, mountain — glowing brightly at night/sunset/rain)
  const lightsLit = weather.lightsOnAuto || track.id === 'city_night';
  const poleStep = quality === 'low' ? 10 : 6;
  const poleCount = Math.ceil(n / poleStep);
  const poleGeo = new THREE.BoxGeometry(0.24, 6.8, 0.24);
  const poleMat = new THREE.MeshStandardMaterial({ color: 0x334155, metalness: 0.7, roughness: 0.4 });
  const bulbGeo = new THREE.BoxGeometry(1.4, 0.22, 0.55);
  const bulbMat = new THREE.MeshBasicMaterial({ color: lightsLit ? 0xffe8a3 : 0x94a3b8 });
  const poles = new THREE.InstancedMesh(poleGeo, poleMat, poleCount);
  const bulbs = new THREE.InstancedMesh(bulbGeo, bulbMat, poleCount);
  let pIdx = 0;
  for (let i = 0; i < n; i += poleStep) {
    const s = samples[i];
    if (s.isTunnel) continue;
    const side = (pIdx % 2 === 0) ? 1 : -1;
    const px = s.x + s.rx * side * (maxWall + 0.9);
    const pz = s.z + s.rz * side * (maxWall + 0.9);
    dummy.position.set(px, s.y + 3.4, pz);
    dummy.rotation.set(0, s.yaw, 0);
    dummy.scale.set(1, 1, 1);
    dummy.updateMatrix();
    poles.setMatrixAt(pIdx, dummy.matrix);

    dummy.position.set(px - s.rx * side * 0.7, s.y + 6.7, pz - s.rz * side * 0.7);
    dummy.updateMatrix();
    bulbs.setMatrixAt(pIdx, dummy.matrix);
    pIdx++;
  }
  poles.count = pIdx;
  bulbs.count = pIdx;
  poles.instanceMatrix.needsUpdate = true;
  bulbs.instanceMatrix.needsUpdate = true;
  group.add(poles, bulbs);

  return group;
}

/**
 * Dynamic Particle Systems: rain streaks + tire smoke / desert dust + collision sparks.
 */
export function createParticleSystem(weather, track, quality = 'medium') {
  const group = new THREE.Group();
  const scale = quality === 'low' ? 0.5 : (quality === 'high' ? 1.2 : 0.85);

  // Rain streaks
  let rainMesh = null;
  let rainPositions = null;
  const rainCount = weather.rainIntensity > 0 ? Math.floor(420 * scale) : 0;
  if (rainCount > 0) {
    rainPositions = new Float32Array(rainCount * 6);
    for (let i = 0; i < rainCount; i++) {
      const rx = (Math.random() - 0.5) * 60;
      const ry = Math.random() * 26;
      const rz = (Math.random() - 0.5) * 60;
      rainPositions[i * 6] = rx;
      rainPositions[i * 6 + 1] = ry;
      rainPositions[i * 6 + 2] = rz;
      rainPositions[i * 6 + 3] = rx - 0.15;
      rainPositions[i * 6 + 4] = ry - 1.3;
      rainPositions[i * 6 + 5] = rz;
    }
    const rGeo = new THREE.BufferGeometry();
    rGeo.setAttribute('position', new THREE.BufferAttribute(rainPositions, 3));
    const rMat = new THREE.LineBasicMaterial({ color: 0xcbd5e1, transparent: true, opacity: 0.45 });
    rainMesh = new THREE.LineSegments(rGeo, rMat);
    rainMesh.frustumCulled = false;
    group.add(rainMesh);
  }

  // Smoke / dust pool
  const dustCount = Math.floor(130 * scale);
  const dustPos = new Float32Array(dustCount * 3);
  const dustVel = new Float32Array(dustCount * 3);
  const dustLife = new Float32Array(dustCount);
  for (let i = 0; i < dustCount; i++) dustPos[i * 3 + 1] = -999;

  const dustGeo = new THREE.BufferGeometry();
  dustGeo.setAttribute('position', new THREE.BufferAttribute(dustPos, 3));
  const dustMat = new THREE.PointsMaterial({
    color: track.surface === 'dirt' ? 0xc29563 : 0xe2e8f0,
    size: track.surface === 'dirt' ? 1.85 : 1.25,
    transparent: true,
    opacity: track.surface === 'dirt' ? 0.58 : 0.42,
    depthWrite: false
  });
  const dustPoints = new THREE.Points(dustGeo, dustMat);
  dustPoints.frustumCulled = false;
  group.add(dustPoints);

  // Sparks pool
  const sparkCount = Math.floor(48 * scale);
  const sparkPos = new Float32Array(sparkCount * 3);
  const sparkVel = new Float32Array(sparkCount * 3);
  const sparkLife = new Float32Array(sparkCount);
  for (let i = 0; i < sparkCount; i++) sparkPos[i * 3 + 1] = -999;
  const sparkGeo = new THREE.BufferGeometry();
  sparkGeo.setAttribute('position', new THREE.BufferAttribute(sparkPos, 3));
  const sparkMat = new THREE.PointsMaterial({
    color: 0xfbbf24,
    size: 0.45,
    transparent: true,
    opacity: 0.95,
    blending: THREE.AdditiveBlending,
    depthWrite: false
  });
  const sparkPoints = new THREE.Points(sparkGeo, sparkMat);
  sparkPoints.frustumCulled = false;
  group.add(sparkPoints);

  let dustCursor = 0;
  let sparkCursor = 0;

  return {
    group,
    emitDust(x, y, z, vx, vz, count = 1) {
      for (let k = 0; k < count; k++) {
        const i = dustCursor % dustCount;
        dustCursor++;
        dustPos[i * 3] = x + (Math.random() - 0.5) * 0.5;
        dustPos[i * 3 + 1] = y + 0.15;
        dustPos[i * 3 + 2] = z + (Math.random() - 0.5) * 0.5;
        dustVel[i * 3] = vx * 0.18 + (Math.random() - 0.5) * 2.2;
        dustVel[i * 3 + 1] = 1.2 + Math.random() * 2.0;
        dustVel[i * 3 + 2] = vz * 0.18 + (Math.random() - 0.5) * 2.2;
        dustLife[i] = 0.65 + Math.random() * 0.55;
      }
    },
    emitSparks(x, y, z, count = 12) {
      for (let k = 0; k < count; k++) {
        const i = sparkCursor % sparkCount;
        sparkCursor++;
        sparkPos[i * 3] = x;
        sparkPos[i * 3 + 1] = y + 0.4;
        sparkPos[i * 3 + 2] = z;
        sparkVel[i * 3] = (Math.random() - 0.5) * 14;
        sparkVel[i * 3 + 1] = 2 + Math.random() * 7;
        sparkVel[i * 3 + 2] = (Math.random() - 0.5) * 14;
        sparkLife[i] = 0.25 + Math.random() * 0.25;
      }
    },
    update(dtSec, focusPos) {
      // Update rain streaks around active camera
      if (rainMesh && focusPos) {
        rainMesh.position.set(focusPos.x, focusPos.y - 6, focusPos.z);
        for (let i = 0; i < rainCount; i++) {
          let ry = rainPositions[i * 6 + 1] - 32 * dtSec;
          if (ry < 0) ry += 26;
          rainPositions[i * 6 + 1] = ry;
          rainPositions[i * 6 + 4] = ry - 1.3;
        }
        rainMesh.geometry.attributes.position.needsUpdate = true;
      }

      // Update dust/smoke
      let dirtyD = false;
      for (let i = 0; i < dustCount; i++) {
        if (dustLife[i] > 0) {
          dustLife[i] -= dtSec;
          dustPos[i * 3] += dustVel[i * 3] * dtSec;
          dustPos[i * 3 + 1] += dustVel[i * 3 + 1] * dtSec;
          dustPos[i * 3 + 2] += dustVel[i * 3 + 2] * dtSec;
          if (dustLife[i] <= 0) dustPos[i * 3 + 1] = -999;
          dirtyD = true;
        }
      }
      if (dirtyD) dustGeo.attributes.position.needsUpdate = true;

      // Update sparks
      let dirtyS = false;
      for (let i = 0; i < sparkCount; i++) {
        if (sparkLife[i] > 0) {
          sparkLife[i] -= dtSec;
          sparkVel[i * 3 + 1] -= 18 * dtSec;
          sparkPos[i * 3] += sparkVel[i * 3] * dtSec;
          sparkPos[i * 3 + 1] += sparkVel[i * 3 + 1] * dtSec;
          sparkPos[i * 3 + 2] += sparkVel[i * 3 + 2] * dtSec;
          if (sparkLife[i] <= 0) sparkPos[i * 3 + 1] = -999;
          dirtyS = true;
        }
      }
      if (dirtyS) sparkGeo.attributes.position.needsUpdate = true;
    }
  };
}
