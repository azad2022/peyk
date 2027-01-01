/**
 * PEYK RACING — High-Craft 3D Track, Boulevard, Terrain, Atmospheric Sky & Particle Builder
 *
 * Uses worldValidator.js for deterministic seeded footprint-safe prop placement and
 * strictly non-piercing terrain heightfields. All slope rotations use Euler order 'YXZ'.
 */
import * as THREE from '../libs/three.module.js';
import {
  buildDeterministicWorldLayout,
  isMedianActiveAtT,
  sampleTerrainHeight
} from './worldValidator.js';
import {
  buildCrossedCardGeometry,
  buildModularBuildingMesh,
  buildTehranTowerLandmark,
  getPersianShopSignTextures,
  makeArchitecturalFacadeTexture,
  makeCheckeredTexture,
  makeChevronTexture,
  makeGlowTexture,
  makeGrassCardTexture,
  makePalmCardTexture,
  makePersianRoadSignTexture,
  makePineCardTexture,
  makeRoadBumpTexture,
  makeRoadRoughnessTexture,
  makeRoadTexture,
  makeShoulderTexture,
  makeSmokeTexture,
  makeTerrainTexture
} from './worldAssets.js';

export function buildSkyDome(weather) {
  const sunDir = weather.id === 'sunset'
    ? new THREE.Vector3(0.68, 0.14, -0.72).normalize()
    : (weather.id === 'night'
      ? new THREE.Vector3(-0.46, 0.56, 0.68).normalize()
      : new THREE.Vector3(0.55, 0.62, -0.56).normalize());

  const geo = new THREE.SphereGeometry(920, 22, 12);
  const uniforms = {
    topColor: { value: new THREE.Color(weather.skyTop) },
    midColor: { value: new THREE.Color(weather.skyMid) },
    botColor: { value: new THREE.Color(weather.skyBot) },
    sunColor: { value: new THREE.Color(weather.sunColor) },
    uSunDir: { value: sunDir },
    uTime: { value: 0 },
    uCloudCov: { value: weather.id === 'cloudy' ? 0.85 : (weather.id === 'rain' ? 0.96 : (weather.id === 'night' ? 0.25 : 0.48)) },
    uIsNight: { value: weather.id === 'night' ? 1.0 : 0.0 },
    uSunGlow: { value: weather.id === 'sunset' ? 1.35 : (weather.id === 'rain' || weather.id === 'cloudy' ? 0.25 : 0.95) }
  };

  const mat = new THREE.ShaderMaterial({
    side: THREE.BackSide,
    depthWrite: false,
    uniforms,
    vertexShader: `
      varying vec3 vDir;
      void main() {
        vec4 wp = modelMatrix * vec4(position, 1.0);
        vDir = normalize(position);
        gl_Position = projectionMatrix * viewMatrix * wp;
      }
    `,
    fragmentShader: `
      precision mediump float;
      uniform vec3 topColor, midColor, botColor, sunColor, uSunDir;
      uniform float uTime, uCloudCov, uIsNight, uSunGlow;
      varying vec3 vDir;

      float hash(vec2 p) {
        vec3 p3 = fract(vec3(p.xyx) * 0.1031);
        p3 += dot(p3, p3.yzx + 33.33);
        return fract((p3.x + p3.y) * p3.z);
      }
      float noise(vec2 p) {
        vec2 i = floor(p);
        vec2 f = fract(p);
        f = f * f * (3.0 - 2.0 * f);
        return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
      }
      float fbm(vec2 p) {
        return 0.65 * noise(p) + 0.35 * noise(p * 2.07 + vec2(1.7, 5.2));
      }
      void main() {
        vec3 d = normalize(vDir);
        float h = d.y;
        float tTop = pow(max(h, 0.0001), 0.62);
        vec3 col = h >= 0.0
          ? mix(midColor, topColor, clamp(tTop, 0.0, 1.0))
          : mix(midColor, botColor, clamp(-h * 2.4, 0.0, 1.0));
        float hBand = exp(-abs(h - 0.02) * 8.5) * (0.28 + 0.25 * uSunGlow);
        col = mix(col, mix(botColor, sunColor, uSunGlow * 0.32), clamp(hBand, 0.0, 0.65));
        float sunAmt = max(dot(d, normalize(uSunDir)), 0.0);
        if (uIsNight < 0.5) {
          float halo = pow(max(sunAmt, 0.0001), 12.0) * 0.42 * uSunGlow;
          float disc = smoothstep(0.9978, 0.9992, sunAmt) * (1.2 + uSunGlow * 0.5);
          col += sunColor * (halo + disc);
        } else {
          float mHalo = pow(max(sunAmt, 0.0001), 20.0) * 0.28;
          float mDisc = smoothstep(0.9985, 0.9993, sunAmt) * 1.15;
          col += vec3(0.75, 0.85, 1.0) * (mHalo + mDisc);
          if (h > 0.05) {
            vec2 sp = floor((d.xz / (h + 0.35)) * 180.0);
            float st = hash(sp);
            if (st > 0.9935) {
              float twinkle = 0.55 + 0.45 * sin(uTime * 2.8 + st * 400.0);
              col += vec3(0.85, 0.92, 1.0) * twinkle * smoothstep(0.05, 0.35, h) * 0.9;
            }
          }
        }
        if (h > 0.02 && uCloudCov > 0.05) {
          vec2 cuv = (d.xz / (h + 0.16)) * 1.15 + vec2(uTime * 0.012, uTime * 0.005);
          float n1 = fbm(cuv);
          float mask = smoothstep(0.68 - uCloudCov * 0.36, 0.86 - uCloudCov * 0.22, n1);
          float fadeH = smoothstep(0.02, 0.22, h);
          vec3 cloudCol = mix(mix(midColor, vec3(0.92, 0.94, 0.98), 0.55), sunColor * 1.08, pow(max(sunAmt, 0.0001), 4.0) * 0.55 + uSunGlow * 0.12);
          if (uIsNight > 0.5) cloudCol = mix(vec3(0.06, 0.10, 0.20), vec3(0.18, 0.25, 0.38), pow(max(sunAmt, 0.0001), 3.0));
          col = mix(col, cloudCol, mask * fadeH * (0.48 + uCloudCov * 0.28));
        }
        gl_FragColor = vec4(col, 1.0);
      }
    `
  });

  const mesh = new THREE.Mesh(geo, mat);
  mesh.userData = {
    update(timeSec) { uniforms.uTime.value = timeSec; }
  };
  return mesh;
}

function buildRibbon(samples, offsetLeft, offsetRight, yOffLeft, yOffRight, uRepeatLen, closed = true) {
  const n = samples.length;
  const count = closed ? n + 1 : n;
  const positions = new Float32Array(count * 2 * 3);
  const uvs = new Float32Array(count * 2 * 2);
  const indices = [];
  for (let i = 0; i < count; i++) {
    const s = samples[i % n];
    const vCoord = (i / n) * uRepeatLen;
    const pBase = i * 6;
    positions[pBase] = s.x + s.rx * offsetLeft;
    positions[pBase + 1] = s.y + yOffLeft;
    positions[pBase + 2] = s.z + s.rz * offsetLeft;
    positions[pBase + 3] = s.x + s.rx * offsetRight;
    positions[pBase + 4] = s.y + yOffRight;
    positions[pBase + 5] = s.z + s.rz * offsetRight;
    const uvBase = i * 4;
    uvs[uvBase] = 0; uvs[uvBase + 1] = vCoord;
    uvs[uvBase + 2] = 1; uvs[uvBase + 3] = vCoord;
    if (i < count - 1) {
      const a = i * 2, b = a + 1, c = a + 2, d = a + 3;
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

/**
 * Continuous smooth guardrail strip along left or right shoulder (no boxy rotated gaps!).
 */
function buildSmoothRailRibbon(samples, lateralOffset, yBottom, yTop) {
  const n = samples.length;
  const count = n + 1;
  const positions = new Float32Array(count * 2 * 3);
  const indices = [];
  for (let i = 0; i < count; i++) {
    const s = samples[i % n];
    const px = s.x + s.rx * lateralOffset;
    const pz = s.z + s.rz * lateralOffset;
    const pBase = i * 6;
    positions[pBase] = px; positions[pBase + 1] = s.y + yBottom; positions[pBase + 2] = pz;
    positions[pBase + 3] = px; positions[pBase + 4] = s.y + yTop; positions[pBase + 5] = pz;
    if (i < count - 1) {
      const a = i * 2, b = a + 1, c = a + 2, d = a + 3;
      indices.push(a, b, c, b, d, c, a, c, b, b, c, d);
    }
  }
  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
  geo.setIndex(indices);
  geo.computeVertexNormals();
  return geo;
}

export function buildTrackEnvironment(track, weather, quality = 'medium', worldSeed = null) {
  const group = new THREE.Group();
  const samples = track.samples;
  const n = samples.length;
  const halfRoad = track.halfRoad;
  const maxWall = track.maxWallOffset;
  const texRepeat = Math.max(18, Math.round(track.totalLength / 22));
  const isWet = weather.rainIntensity > 0 || track.surface === 'wet_asphalt';

  const layout = buildDeterministicWorldLayout(track, quality, worldSeed);
  // Share exact solid prop obstacles with trackSystem physics & camera clipper
  track.obstacles = layout.obstacles;

  // 1) Main PBR Road Ribbon (2-lane or 4-lane boulevard)
  const roadMat = new THREE.MeshStandardMaterial({
    map: makeRoadTexture(track.surface, track.laneCount || 2),
    roughnessMap: makeRoadRoughnessTexture(track.surface),
    bumpMap: makeRoadBumpTexture(track.surface),
    bumpScale: track.surface === 'dirt' ? 0.14 : 0.045,
    roughness: isWet ? 0.30 : (track.surface === 'dirt' ? 0.96 : 0.86),
    metalness: isWet ? 0.34 : 0.06
  });
  const roadMesh = new THREE.Mesh(buildRibbon(samples, -halfRoad, halfRoad, 0.02, 0.02, texRepeat), roadMat);
  roadMesh.receiveShadow = true;
  group.add(roadMesh);

  // 2) Textured Shoulders / Sidewalks + Embankment Verge Skirts (welds road seamlessly to terrain!)
  const shoulderMat = new THREE.MeshStandardMaterial({
    map: makeShoulderTexture(track.id),
    roughness: 0.92,
    metalness: 0.06
  });
  const shY = track.id === 'city_night' ? 0.14 : 0.0;
  const shL = new THREE.Mesh(buildRibbon(samples, -maxWall, -halfRoad, shY, shY, texRepeat * 1.6), shoulderMat);
  const shR = new THREE.Mesh(buildRibbon(samples, halfRoad, maxWall, shY, shY, texRepeat * 1.6), shoulderMat);
  shL.receiveShadow = true; shR.receiveShadow = true;
  group.add(shL, shR);

  // Embankment slope skirts (outer wall -> sloped down 3.6m below road edge so ZERO floating gaps exist)
  const embColor = track.id === 'desert_rally' ? 0x9c6d42 : (track.id === 'coastal' ? 0xb5a474 : (track.id === 'city_night' ? 0x1e293b : 0x45523b));
  const embMat = new THREE.MeshStandardMaterial({ color: embColor, roughness: 0.96 });
  const embL = new THREE.Mesh(buildRibbon(samples, -(maxWall + 5.5), -maxWall, -3.2, shY - 0.05, texRepeat), embMat);
  const embR = new THREE.Mesh(buildRibbon(samples, maxWall, maxWall + 5.5, shY - 0.05, -3.2, texRepeat), embMat);
  group.add(embL, embR);

  // 3) Checkered Start/Finish Line (YXZ Euler order so slopes never twist it!) + Grand Race Gantry
  const s0 = samples[0];
  const startLine = new THREE.Mesh(
    new THREE.PlaneGeometry(track.roadWidth, 3.8),
    new THREE.MeshBasicMaterial({ map: makeCheckeredTexture(), polygonOffset: true, polygonOffsetFactor: -2 })
  );
  startLine.rotation.order = 'YXZ';
  startLine.rotation.set(-Math.PI / 2 + s0.pitch, s0.yaw, 0);
  startLine.position.set(s0.x, s0.y + 0.06, s0.z);
  group.add(startLine);

  const gantryGroup = new THREE.Group();
  gantryGroup.position.set(s0.x, s0.y, s0.z);
  gantryGroup.rotation.order = 'YXZ';
  gantryGroup.rotation.set(0, s0.yaw, 0);
  const gantryMat = new THREE.MeshStandardMaterial({ color: 0x162033, metalness: 0.78, roughness: 0.28 });
  const accentTrimMat = new THREE.MeshStandardMaterial({ color: 0xf59e0b, emissive: 0xf59e0b, emissiveIntensity: 0.38, roughness: 0.3 });
  [-1, 1].forEach((side) => {
    const pillar = new THREE.Mesh(new THREE.BoxGeometry(0.95, 9.2, 0.95), gantryMat);
    pillar.position.set(side * (halfRoad + 1.45), 4.6, 0);
    gantryGroup.add(pillar);
    const pylonGlow = new THREE.Mesh(new THREE.BoxGeometry(0.18, 6.2, 1.0), accentTrimMat);
    pylonGlow.position.set(side * (halfRoad + 1.0), 4.2, 0);
    gantryGroup.add(pylonGlow);
  });
  const crossbar = new THREE.Mesh(new THREE.BoxGeometry(track.roadWidth + 4.4, 2.1, 1.1), gantryMat);
  crossbar.position.set(0, 8.6, 0);
  gantryGroup.add(crossbar);

  const bannerTex = makeCheckeredTexture();
  const banner = new THREE.Mesh(
    new THREE.PlaneGeometry(track.roadWidth + 1.4, 1.2),
    new THREE.MeshBasicMaterial({ map: bannerTex, side: THREE.DoubleSide })
  );
  banner.position.set(0, 8.85, 0.58);
  gantryGroup.add(banner);
  const bannerBack = banner.clone();
  bannerBack.position.z = -0.58;
  gantryGroup.add(bannerBack);

  const gantryLights = [];
  for (let i = -2; i <= 2; i++) {
    const podMat = new THREE.MeshBasicMaterial({ color: 0x2a1414 });
    const pod = new THREE.Mesh(new THREE.SphereGeometry(0.32, 10, 10), podMat);
    pod.position.set(i * 1.45, 7.62, 0.56);
    gantryGroup.add(pod);
    gantryLights.push(podMat);
  }
  group.add(gantryGroup);
  group.userData.gantryLights = gantryLights;

  // 4) Smooth Continuous Guardrail Ribbon + Vertical Posts + Kerbs + Chevron Boards
  const railMat = new THREE.MeshStandardMaterial({
    color: track.id === 'city_night' ? 0x64748b : 0xcbd5e1,
    metalness: 0.72, roughness: 0.30, side: THREE.DoubleSide
  });
  group.add(
    new THREE.Mesh(buildSmoothRailRibbon(samples, -maxWall, 0.42, 0.92), railMat),
    new THREE.Mesh(buildSmoothRailRibbon(samples, maxWall, 0.42, 0.92), railMat)
  );

  const dummy = new THREE.Object3D();
  dummy.rotation.order = 'YXZ';

  // Rail posts (instanced)
  const postStep = quality === 'low' ? 4 : 2;
  const postCount = Math.ceil(n / postStep) * 2;
  const postGeo = new THREE.BoxGeometry(0.18, 0.95, 0.18);
  const postMat = new THREE.MeshStandardMaterial({ color: 0x475569, metalness: 0.6, roughness: 0.4 });
  const posts = new THREE.InstancedMesh(postGeo, postMat, postCount);
  let postIdx = 0;
  for (let i = 0; i < n; i += postStep) {
    const s = samples[i];
    [-1, 1].forEach((side) => {
      if (postIdx >= postCount) return;
      dummy.position.set(s.x + s.rx * side * (maxWall + 0.08), s.y + 0.46, s.z + s.rz * side * (maxWall + 0.08));
      dummy.rotation.set(0, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      posts.setMatrixAt(postIdx++, dummy.matrix);
    });
  }
  posts.count = postIdx; posts.instanceMatrix.needsUpdate = true;
  group.add(posts);

  // Racing kerbs & reflective corner chevrons (fixed YXZ order!)
  const kerbGeo = new THREE.BoxGeometry(1.05, 0.16, track.segArc * 1.08);
  const kerbMat = new THREE.MeshStandardMaterial({ color: 0xffffff, roughness: 0.62 });
  const kerbMesh = new THREE.InstancedMesh(kerbGeo, kerbMat, n * 2);
  const chevronGeo = new THREE.BoxGeometry(0.18, 0.95, 2.2);
  const chevronMat = new THREE.MeshBasicMaterial({ map: makeChevronTexture() });
  const chevronMesh = new THREE.InstancedMesh(chevronGeo, chevronMat, Math.ceil(n / 2));
  const cRed = new THREE.Color(track.id === 'desert_rally' ? 0xd97706 : 0xdc2626);
  const cWhite = new THREE.Color(0xf8fafc);
  let kIdx = 0, chIdx = 0;
  for (let i = 0; i < n; i++) {
    const s = samples[i];
    const absCurv = Math.abs(s.curvature);
    if (absCurv > 0.0028 && track.surface !== 'dirt') {
      [-1, 1].forEach((side) => {
        dummy.position.set(s.x + s.rx * side * (halfRoad + 0.48), s.y + 0.08, s.z + s.rz * side * (halfRoad + 0.48));
        dummy.rotation.set(s.pitch, s.yaw, 0);
        dummy.scale.set(1, 1, 1);
        dummy.updateMatrix();
        kerbMesh.setMatrixAt(kIdx, dummy.matrix);
        kerbMesh.setColorAt(kIdx, i % 2 === 0 ? cRed : cWhite);
        kIdx++;
      });
    }
    if (!s.isTunnel && absCurv > 0.0052 && i % 3 === 0 && chIdx < chevronMesh.count) {
      const outerSide = s.curvature > 0 ? -1 : 1;
      dummy.position.set(s.x + s.rx * outerSide * (maxWall + 0.45), s.y + 1.42, s.z + s.rz * outerSide * (maxWall + 0.45));
      dummy.rotation.set(0, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      chevronMesh.setMatrixAt(chIdx++, dummy.matrix);
    }
  }
  if (kIdx > 0) {
    kerbMesh.count = kIdx; kerbMesh.instanceMatrix.needsUpdate = true;
    if (kerbMesh.instanceColor) kerbMesh.instanceColor.needsUpdate = true;
    group.add(kerbMesh);
  } else { kerbGeo.dispose(); kerbMat.dispose(); }
  if (chIdx > 0) {
    chevronMesh.count = chIdx; chevronMesh.instanceMatrix.needsUpdate = true;
    group.add(chevronMesh);
  } else { chevronGeo.dispose(); chevronMat.dispose(); }

  // 5) Raised Planted Boulevard Median (city_night ONLY — with safe openings!)
  if ((track.medianWidth || 0) > 0.5) {
    const medIndices = [];
    for (let i = 0; i < n; i++) {
      if (isMedianActiveAtT(track, samples[i].t)) medIndices.push(i);
    }
    if (medIndices.length > 0) {
      const medGeo = new THREE.BoxGeometry(track.medianWidth, 0.38, track.segArc * 1.06);
      const medMat = new THREE.MeshStandardMaterial({ color: 0x334155, roughness: 0.78 });
      const medCurbs = new THREE.InstancedMesh(medGeo, medMat, medIndices.length);
      const turfGeo = new THREE.BoxGeometry(track.medianWidth - 0.5, 0.14, track.segArc * 1.04);
      const turfMat = new THREE.MeshStandardMaterial({ color: 0x2f5e34, roughness: 0.95 });
      const medTurf = new THREE.InstancedMesh(turfGeo, turfMat, medIndices.length);

      for (let k = 0; k < medIndices.length; k++) {
        const s = samples[medIndices[k]];
        dummy.position.set(s.x, s.y + 0.19, s.z);
        dummy.rotation.set(s.pitch, s.yaw, 0);
        dummy.scale.set(1, 1, 1);
        dummy.updateMatrix();
        medCurbs.setMatrixAt(k, dummy.matrix);

        dummy.position.set(s.x, s.y + 0.39, s.z);
        dummy.updateMatrix();
        medTurf.setMatrixAt(k, dummy.matrix);
      }
      medCurbs.count = medIndices.length; medCurbs.instanceMatrix.needsUpdate = true;
      medTurf.count = medIndices.length; medTurf.instanceMatrix.needsUpdate = true;
      group.add(medCurbs, medTurf);
    }

    // Median double-arm lamps & planted median trees
    if (layout.medianLamps.length > 0) {
      const mlPole = new THREE.InstancedMesh(new THREE.BoxGeometry(0.22, 6.8, 0.22), new THREE.MeshStandardMaterial({ color: 0x1f2937, metalness: 0.8, roughness: 0.3 }), layout.medianLamps.length);
      const mlArm = new THREE.InstancedMesh(new THREE.BoxGeometry(3.2, 0.18, 0.42), new THREE.MeshBasicMaterial({ color: 0xffe8a3 }), layout.medianLamps.length);
      layout.medianLamps.forEach((p, idx) => {
        dummy.position.set(p.x, p.y + 3.4, p.z); dummy.rotation.set(0, p.yaw, 0); dummy.scale.set(1, 1, 1); dummy.updateMatrix();
        mlPole.setMatrixAt(idx, dummy.matrix);
        dummy.position.set(p.x, p.y + 6.75, p.z); dummy.updateMatrix();
        mlArm.setMatrixAt(idx, dummy.matrix);
      });
      mlPole.instanceMatrix.needsUpdate = true; mlArm.instanceMatrix.needsUpdate = true;
      group.add(mlPole, mlArm);
    }
    if (layout.medianTrees.length > 0) {
      const mtTrunk = new THREE.InstancedMesh(new THREE.CylinderGeometry(0.18, 0.26, 3.0, 6), new THREE.MeshStandardMaterial({ color: 0x4b3828, roughness: 0.95 }), layout.medianTrees.length);
      const mtCrown = new THREE.InstancedMesh(buildCrossedCardGeometry(3.8, 4.4, 2.2), new THREE.MeshStandardMaterial({ map: makePineCardTexture(), alphaTest: 0.42, side: THREE.DoubleSide, roughness: 0.88 }), layout.medianTrees.length);
      layout.medianTrees.forEach((t, idx) => {
        dummy.position.set(t.x, t.y + 1.5 * t.scale, t.z); dummy.rotation.set(0, t.yaw, 0); dummy.scale.setScalar(t.scale); dummy.updateMatrix();
        mtTrunk.setMatrixAt(idx, dummy.matrix);
        dummy.position.set(t.x, t.y + 2.2 * t.scale, t.z); dummy.updateMatrix();
        mtCrown.setMatrixAt(idx, dummy.matrix);
      });
      mtTrunk.instanceMatrix.needsUpdate = true; mtCrown.instanceMatrix.needsUpdate = true;
      group.add(mtTrunk, mtCrown);
    }
  }

  // 6) Ribbed Arched Tunnels (fixed YXZ!) & Bridges
  const tunnelIndices = [], bridgeIndices = [];
  for (let i = 0; i < n; i++) {
    if (samples[i].isTunnel) tunnelIndices.push(i);
    if (samples[i].isBridge) bridgeIndices.push(i);
  }
  if (tunnelIndices.length > 0) {
    const tunnelMat = new THREE.MeshStandardMaterial({ color: 0x263142, roughness: 0.92, side: THREE.DoubleSide });
    const archR = maxWall + 1.0;
    const tunnelArchGeo = new THREE.CylinderGeometry(archR, archR, track.segArc * 1.18, 14, 1, true, 0, Math.PI);
    tunnelArchGeo.rotateZ(Math.PI / 2);
    tunnelArchGeo.rotateY(Math.PI / 2);
    const arches = new THREE.InstancedMesh(tunnelArchGeo, tunnelMat, tunnelIndices.length);
    for (let k = 0; k < tunnelIndices.length; k++) {
      const s = samples[tunnelIndices[k]];
      dummy.position.set(s.x, s.y - 0.5, s.z);
      dummy.rotation.set(s.pitch, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      arches.setMatrixAt(k, dummy.matrix);
    }
    arches.count = tunnelIndices.length; arches.instanceMatrix.needsUpdate = true;
    group.add(arches);

    const lampIndices = tunnelIndices.filter((i) => i % 2 === 0);
    if (lampIndices.length > 0) {
      const lampGeo = new THREE.BoxGeometry(2.8, 0.28, 1.1);
      const lampMat = new THREE.MeshBasicMaterial({ color: 0xfed7aa });
      const lamps = new THREE.InstancedMesh(lampGeo, lampMat, lampIndices.length);
      for (let k = 0; k < lampIndices.length; k++) {
        const s = samples[lampIndices[k]];
        dummy.position.set(s.x, s.y + archR - 1.4, s.z);
        dummy.rotation.set(s.pitch, s.yaw, 0);
        dummy.scale.set(1, 1, 1);
        dummy.updateMatrix();
        lamps.setMatrixAt(k, dummy.matrix);
      }
      lamps.count = lampIndices.length; lamps.instanceMatrix.needsUpdate = true;
      group.add(lamps);
    }
  }
  if (bridgeIndices.length > 0) {
    const concreteMat = new THREE.MeshStandardMaterial({ color: 0x64748b, roughness: 0.85 });
    const decks = new THREE.InstancedMesh(new THREE.BoxGeometry(track.roadWidth + track.shoulderWidth * 2, 1.0, track.segArc * 1.12), concreteMat, bridgeIndices.length);
    for (let k = 0; k < bridgeIndices.length; k++) {
      const s = samples[bridgeIndices[k]];
      dummy.position.set(s.x, s.y - 0.52, s.z);
      dummy.rotation.set(s.pitch, s.yaw, 0);
      dummy.scale.set(1, 1, 1);
      dummy.updateMatrix();
      decks.setMatrixAt(k, dummy.matrix);
    }
    decks.count = bridgeIndices.length; decks.instanceMatrix.needsUpdate = true;
    group.add(decks);

    const pierIndices = bridgeIndices.filter((i) => i % 4 === 0);
    if (pierIndices.length > 0) {
      const piers = new THREE.InstancedMesh(new THREE.BoxGeometry(track.roadWidth * 0.72, 1, 2.3), concreteMat, pierIndices.length);
      for (let k = 0; k < pierIndices.length; k++) {
        const s = samples[pierIndices[k]];
        const pierH = Math.max(8, s.y + 14);
        dummy.position.set(s.x, s.y - pierH * 0.5 - 0.2, s.z);
        dummy.rotation.set(0, s.yaw, 0);
        dummy.scale.set(1, pierH, 1);
        dummy.updateMatrix();
        piers.setMatrixAt(k, dummy.matrix);
      }
      piers.count = pierIndices.length; piers.instanceMatrix.needsUpdate = true;
      group.add(piers);
    }
  }

  // 7) High-Resolution Sculpted Terrain (strictly <= road surface minus clearance everywhere!)
  const terrainRes = quality === 'low' ? 42 : (quality === 'high' ? 76 : 58);
  const terrainSize = 1220;
  const terrainGeo = new THREE.PlaneGeometry(terrainSize, terrainSize, terrainRes, terrainRes);
  terrainGeo.rotateX(-Math.PI / 2);
  const posAttr = terrainGeo.attributes.position;
  const colors = new Float32Array(posAttr.count * 3);
  const tmpCol = new THREE.Color();

  for (let i = 0; i < posAttr.count; i++) {
    const vx = posAttr.getX(i) + 120;
    const vz = posAttr.getZ(i) - 20;
    posAttr.setX(i, vx); posAttr.setZ(i, vz);
    const h = sampleTerrainHeight(track, vx, vz);
    posAttr.setY(i, h);

    if (track.id === 'mountain') {
      if (h > 64) tmpCol.setHex(0xe2e8f0);
      else if (h > 34) tmpCol.setHex(0x6b7280);
      else if (h > 14) tmpCol.setHex(0x416638);
      else tmpCol.setHex(0x2f4f2b);
    } else if (track.id === 'coastal') {
      const seaDist = Math.max(vx - 215, -vz - 225);
      if (seaDist > 18) tmpCol.setHex(0x7c7250);
      else if (h > 9) tmpCol.setHex(0x4a7b47);
      else tmpCol.setHex(0xdcc994);
    } else if (track.id === 'desert_rally') {
      tmpCol.setHex(h > 10 ? 0xdca468 : (h > 2 ? 0xc28a52 : 0x9c683a));
    } else {
      tmpCol.setHex(0x192231);
    }
    colors[i * 3] = tmpCol.r; colors[i * 3 + 1] = tmpCol.g; colors[i * 3 + 2] = tmpCol.b;
  }
  terrainGeo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
  terrainGeo.computeVertexNormals();
  const terrainMesh = new THREE.Mesh(terrainGeo, new THREE.MeshStandardMaterial({
    map: makeTerrainTexture(track.id),
    vertexColors: true,
    roughness: track.id === 'city_night' ? 0.65 : 0.96,
    metalness: track.id === 'city_night' ? 0.16 : 0.02
  }));
  terrainMesh.receiveShadow = true;
  group.add(terrainMesh);

  // Alborz snowy peak silhouette ring (far backdrop mountains)
  if (track.id === 'mountain') {
    const peakGeo = new THREE.ConeGeometry(85, 160, 7);
    const peakMat = new THREE.MeshStandardMaterial({ color: 0xcbd5e1, roughness: 0.9 });
    const snowMat = new THREE.MeshBasicMaterial({ color: 0xf1f5f9 });
    const peaks = new THREE.InstancedMesh(peakGeo, peakMat, 14);
    const caps = new THREE.InstancedMesh(new THREE.ConeGeometry(34, 62, 7), snowMat, 14);
    for (let i = 0; i < 14; i++) {
      const ang = (i / 14) * Math.PI * 2;
      const dist = 480 + (i % 3) * 80;
      const px = 110 + Math.cos(ang) * dist;
      const pz = -20 + Math.sin(ang) * dist;
      const sc = 0.85 + (i % 4) * 0.28;
      dummy.position.set(px, 55 * sc, pz); dummy.rotation.set(0, ang, 0); dummy.scale.set(sc * 1.2, sc, sc * 1.2); dummy.updateMatrix();
      peaks.setMatrixAt(i, dummy.matrix);
      dummy.position.set(px, 118 * sc, pz); dummy.scale.set(sc * 1.2, sc, sc * 1.2); dummy.updateMatrix();
      caps.setMatrixAt(i, dummy.matrix);
    }
    peaks.instanceMatrix.needsUpdate = true; caps.instanceMatrix.needsUpdate = true;
    group.add(peaks, caps);
  }

  // Animated shimmering Gulf ocean shader
  let waterUpdater = null;
  if (track.waterLevel !== null) {
    const waterGeo = new THREE.PlaneGeometry(2000, 2000, 24, 24);
    waterGeo.rotateX(-Math.PI / 2);
    const wUniforms = {
      uTime: { value: 0 },
      uBaseColor: { value: new THREE.Color(weather.id === 'sunset' ? 0x1e4d6b : (weather.id === 'night' ? 0x08192c : 0x0891b2)) },
      uFoamColor: { value: new THREE.Color(weather.id === 'sunset' ? 0xfbbf24 : (weather.id === 'night' ? 0x38bdf8 : 0xe0f2fe)) }
    };
    const waterMat = new THREE.ShaderMaterial({
      transparent: true,
      uniforms: wUniforms,
      vertexShader: `
        uniform float uTime;
        varying vec2 vUv;
        void main() {
          vUv = position.xz * 0.04;
          vec3 p = position;
          p.y += sin(p.x * 0.03 + uTime * 1.4) * 0.25 + cos(p.z * 0.025 + uTime * 1.1) * 0.20;
          gl_Position = projectionMatrix * modelViewMatrix * vec4(p, 1.0);
        }
      `,
      fragmentShader: `
        precision mediump float;
        uniform float uTime;
        uniform vec3 uBaseColor, uFoamColor;
        varying vec2 vUv;
        void main() {
          float w = sin(vUv.x * 4.5 + uTime * 1.5) * cos(vUv.y * 4.0 - uTime * 1.2);
          float shimmer = smoothstep(0.65, 0.98, w) * 0.35;
          vec3 col = mix(uBaseColor, uFoamColor, shimmer);
          gl_FragColor = vec4(col, 0.88);
        }
      `
    });
    const water = new THREE.Mesh(waterGeo, waterMat);
    water.position.y = track.waterLevel;
    group.add(water);
    waterUpdater = (t) => { wUniforms.uTime.value = t; };
  }

  // 8) Alpha Leaf-Card Trees & Palms (InstancedMesh, low draw calls, lush silhouettes!)
  if (layout.trees.length > 0) {
    const isPalm = track.id === 'coastal';
    const trunkGeo = new THREE.CylinderGeometry(isPalm ? 0.22 : 0.28, isPalm ? 0.42 : 0.52, isPalm ? 9.0 : 5.0, 6);
    const trunkMat = new THREE.MeshStandardMaterial({ color: isPalm ? 0x6b4e38 : 0x4e3528, roughness: 0.95 });
    const cardGeo = isPalm
      ? buildCrossedCardGeometry(7.8, 5.2, 8.8)
      : buildCrossedCardGeometry(7.2, 10.6, 6.2);
    const cardMat = new THREE.MeshStandardMaterial({
      map: isPalm ? makePalmCardTexture() : makePineCardTexture(),
      alphaTest: 0.38,
      side: THREE.DoubleSide,
      roughness: 0.88
    });
    const trunks = new THREE.InstancedMesh(trunkGeo, trunkMat, layout.trees.length);
    const cards = new THREE.InstancedMesh(cardGeo, cardMat, layout.trees.length);
    layout.trees.forEach((t, idx) => {
      dummy.position.set(t.x, t.y + (isPalm ? 4.4 : 2.4) * t.scale, t.z);
      dummy.rotation.set(t.lean, t.yaw, t.lean * 0.5);
      dummy.scale.setScalar(t.scale);
      dummy.updateMatrix();
      trunks.setMatrixAt(idx, dummy.matrix);
      dummy.position.set(t.x, t.y, t.z);
      dummy.rotation.set(0, t.yaw, t.lean * 0.4);
      dummy.updateMatrix();
      cards.setMatrixAt(idx, dummy.matrix);
    });
    trunks.instanceMatrix.needsUpdate = true; cards.instanceMatrix.needsUpdate = true;
    group.add(trunks, cards);
  }

  // Grass tufts near road edges
  if (layout.grassTufts.length > 0) {
    const gGeo = buildCrossedCardGeometry(1.7, 1.35, 0.55);
    const gMat = new THREE.MeshStandardMaterial({
      map: makeGrassCardTexture(),
      color: track.id === 'desert_rally' ? 0xb59b60 : 0xffffff,
      alphaTest: 0.4,
      side: THREE.DoubleSide,
      roughness: 0.95
    });
    const tufts = new THREE.InstancedMesh(gGeo, gMat, layout.grassTufts.length);
    layout.grassTufts.forEach((g, idx) => {
      dummy.position.set(g.x, g.y, g.z);
      dummy.rotation.set(0, g.yaw, 0);
      dummy.scale.setScalar(g.scale);
      dummy.updateMatrix();
      tufts.setMatrixAt(idx, dummy.matrix);
    });
    tufts.instanceMatrix.needsUpdate = true;
    group.add(tufts);
  }

  // Rocks / boulders
  if (layout.rocks.length > 0) {
    const rockGeo = new THREE.DodecahedronGeometry(2.4, 0);
    const rockMat = new THREE.MeshStandardMaterial({ color: track.id === 'desert_rally' ? 0xa37146 : 0x64748b, roughness: 0.92 });
    const rocks = new THREE.InstancedMesh(rockGeo, rockMat, layout.rocks.length);
    layout.rocks.forEach((r, idx) => {
      dummy.position.set(r.x, r.y + r.sy * 0.4, r.z);
      dummy.rotation.set(r.tilt, r.yaw, 0);
      dummy.scale.set(r.sx, r.sy, r.sz);
      dummy.updateMatrix();
      rocks.setMatrixAt(idx, dummy.matrix);
    });
    rocks.instanceMatrix.needsUpdate = true;
    group.add(rocks);
  }

  // Lut desert kalut mesas (flat-topped layered sandstone formations)
  if (layout.kaluts.length > 0) {
    const kGeo = new THREE.CylinderGeometry(0.62, 1.0, 1, 7);
    const kMat = new THREE.MeshStandardMaterial({ color: 0xb07746, roughness: 0.95 });
    const kaluts = new THREE.InstancedMesh(kGeo, kMat, layout.kaluts.length);
    layout.kaluts.forEach((k, idx) => {
      dummy.position.set(k.x, k.y + k.h * 0.48, k.z);
      dummy.rotation.set(0, k.yaw, 0);
      dummy.scale.set(k.rx, k.h, k.rz);
      dummy.updateMatrix();
      kaluts.setMatrixAt(idx, dummy.matrix);
    });
    kaluts.instanceMatrix.needsUpdate = true;
    group.add(kaluts);
  }

  // Alborz village houses
  if (layout.villageHouses.length > 0) {
    const hMat = new THREE.MeshStandardMaterial({ map: makeArchitecturalFacadeTexture('house'), roughness: 0.85 });
    const roofMat = new THREE.MeshStandardMaterial({ color: 0x7c2d12, roughness: 0.82 });
    layout.villageHouses.forEach((h) => {
      const hg = new THREE.Group();
      hg.position.set(h.x, h.y, h.z);
      hg.rotation.y = h.yaw;
      const box = new THREE.Mesh(new THREE.BoxGeometry(h.w, h.h, h.d), hMat);
      box.position.y = h.h * 0.5; hg.add(box);
      const roof = new THREE.Mesh(new THREE.ConeGeometry(Math.max(h.w, h.d) * 0.78, 2.2, 4), roofMat);
      roof.position.y = h.h + 1.1; roof.rotation.y = Math.PI / 4; hg.add(roof);
      group.add(hg);
    });
  }

  // Coastal port containers & cranes
  if (layout.portProps.length > 0) {
    const cColors = [0xdc2626, 0x0284c7, 0xd97706, 0x15803d];
    const steelMat = new THREE.MeshStandardMaterial({ color: 0xf59e0b, roughness: 0.45, metalness: 0.65 });
    layout.portProps.forEach((p) => {
      const pg = new THREE.Group();
      pg.position.set(p.x, p.y, p.z);
      pg.rotation.y = p.yaw;
      if (p.isCrane) {
        const leg1 = new THREE.Mesh(new THREE.BoxGeometry(0.9, 18, 0.9), steelMat);
        leg1.position.set(-2.5, 9, 0); pg.add(leg1);
        const leg2 = leg1.clone(); leg2.position.x = 2.5; pg.add(leg2);
        const boom = new THREE.Mesh(new THREE.BoxGeometry(20, 1.4, 1.2), steelMat);
        boom.position.set(4, 18, 0); boom.rotation.z = -0.14; pg.add(boom);
      } else {
        const mat = new THREE.MeshStandardMaterial({ color: cColors[p.colorIdx % cColors.length], roughness: 0.65, metalness: 0.35 });
        const box1 = new THREE.Mesh(new THREE.BoxGeometry(6.0, 2.6, 2.5), mat);
        box1.position.y = 1.3; pg.add(box1);
        const box2 = new THREE.Mesh(new THREE.BoxGeometry(6.0, 2.6, 2.5), new THREE.MeshStandardMaterial({ color: cColors[(p.colorIdx + 1) % cColors.length], roughness: 0.65, metalness: 0.35 }));
        box2.position.set(0, 3.9, 0); pg.add(box2);
      }
      group.add(pg);
    });
  }

  // Modular city buildings (real-world meter-tiled UVs, zero stretched cubes!) + Tehran Milad tower landmark
  if (layout.buildings.length > 0) {
    const shopSignTexs = getPersianShopSignTextures();
    const glassTex = makeArchitecturalFacadeTexture('glass');
    const darkTex = makeArchitecturalFacadeTexture('dark');
    const warmTex = makeArchitecturalFacadeTexture('warm');
    const sharedMats = {
      glass: new THREE.MeshStandardMaterial({ map: glassTex, emissiveMap: glassTex, emissive: 0x99ccff, emissiveIntensity: 0.55, roughness: 0.25, metalness: 0.65 }),
      aptDark: new THREE.MeshStandardMaterial({ map: darkTex, emissiveMap: darkTex, emissive: 0xffd28a, emissiveIntensity: 0.45, roughness: 0.72, metalness: 0.12 }),
      aptWarm: new THREE.MeshStandardMaterial({ map: warmTex, emissiveMap: warmTex, emissive: 0xffd28a, emissiveIntensity: 0.42, roughness: 0.78, metalness: 0.08 }),
      concreteDark: new THREE.MeshStandardMaterial({ color: 0x1e293b, roughness: 0.88 }),
      roofMetal: new THREE.MeshStandardMaterial({ color: 0x64748b, roughness: 0.45, metalness: 0.65 }),
      waterTank: new THREE.MeshStandardMaterial({ color: 0x94a3b8, roughness: 0.5, metalness: 0.4 }),
      neonRim: [0x22d3ee, 0xa855f7, 0xf59e0b, 0xf43f5e].map((c) => new THREE.MeshBasicMaterial({ color: c })),
      awning: [0x0284c7, 0xdc2626, 0x15803d].map((c) => new THREE.MeshStandardMaterial({ color: c, roughness: 0.8 }))
    };
    layout.buildings.forEach((b) => group.add(buildModularBuildingMesh(b, sharedMats, shopSignTexs)));
    const tower = buildTehranTowerLandmark();
    tower.position.set(160, -0.6, -460);
    group.add(tower);
  }

  // Persian roadside signs
  if (layout.signs.length > 0) {
    const poleMat = new THREE.MeshStandardMaterial({ color: 0x475569, metalness: 0.7, roughness: 0.35 });
    layout.signs.forEach((sg) => {
      const sGroup = new THREE.Group();
      sGroup.position.set(sg.x, sg.y, sg.z);
      sGroup.rotation.y = sg.yaw;
      const p = new THREE.Mesh(new THREE.BoxGeometry(0.14, 3.6, 0.14), poleMat);
      p.position.y = 1.8; sGroup.add(p);
      const board = new THREE.Mesh(
        new THREE.PlaneGeometry(2.6, 1.3),
        new THREE.MeshBasicMaterial({ map: makePersianRoadSignTexture(sg.kind, track.id), side: THREE.DoubleSide })
      );
      board.position.set(0, 3.1, 0.09); sGroup.add(board);
      group.add(sGroup);
    });
  }

  // Roadside streetlights + glow halos
  const lightsLit = weather.lightsOnAuto || track.id === 'city_night';
  const poleStep = quality === 'low' ? 12 : 7;
  const poleCount = Math.ceil(n / poleStep);
  const poles = new THREE.InstancedMesh(new THREE.BoxGeometry(0.24, 7.0, 0.24), new THREE.MeshStandardMaterial({ color: 0x334155, metalness: 0.72, roughness: 0.36 }), poleCount);
  const bulbs = new THREE.InstancedMesh(new THREE.BoxGeometry(1.5, 0.22, 0.58), new THREE.MeshBasicMaterial({ color: lightsLit ? 0xffe8a3 : 0x94a3b8 }), poleCount);
  const glowPositions = [];
  let pIdx = 0;
  for (let i = 0; i < n; i += poleStep) {
    const s = samples[i];
    if (s.isTunnel) continue;
    const side = (pIdx % 2 === 0) ? 1 : -1;
    const px = s.x + s.rx * side * (maxWall + 0.9);
    const pz = s.z + s.rz * side * (maxWall + 0.9);
    dummy.position.set(px, s.y + 3.5, pz); dummy.rotation.set(0, s.yaw, 0); dummy.scale.set(1, 1, 1); dummy.updateMatrix();
    poles.setMatrixAt(pIdx, dummy.matrix);
    const bx = px - s.rx * side * 0.75;
    const by = s.y + 6.9;
    const bz = pz - s.rz * side * 0.75;
    dummy.position.set(bx, by, bz); dummy.updateMatrix();
    bulbs.setMatrixAt(pIdx, dummy.matrix);
    if (lightsLit) glowPositions.push(bx, by - 0.15, bz);
    pIdx++;
  }
  poles.count = pIdx; bulbs.count = pIdx;
  poles.instanceMatrix.needsUpdate = true; bulbs.instanceMatrix.needsUpdate = true;
  group.add(poles, bulbs);
  if (glowPositions.length > 0) {
    const gGeo = new THREE.BufferGeometry();
    gGeo.setAttribute('position', new THREE.Float32BufferAttribute(glowPositions, 3));
    group.add(new THREE.Points(gGeo, new THREE.PointsMaterial({
      map: makeGlowTexture(), color: track.id === 'city_night' ? 0xffe6a0 : 0xffd28a,
      size: 9.5, sizeAttenuation: true, transparent: true, opacity: weather.id === 'night' ? 0.56 : 0.34,
      blending: THREE.AdditiveBlending, depthWrite: false
    })));
  }

  group.userData.updateWater = waterUpdater;
  return group;
}

function createSoftPointPool(maxCount, texture, additive = false) {
  const pos = new Float32Array(maxCount * 3);
  const vel = new Float32Array(maxCount * 3);
  const life = new Float32Array(maxCount);
  const maxLife = new Float32Array(maxCount);
  const startSize = new Float32Array(maxCount);
  const endSize = new Float32Array(maxCount);
  const size = new Float32Array(maxCount);
  const alpha = new Float32Array(maxCount);
  const baseAlpha = new Float32Array(maxCount);
  const color = new Float32Array(maxCount * 3);
  for (let i = 0; i < maxCount; i++) {
    pos[i * 3 + 1] = -999; alpha[i] = 0; size[i] = 1;
    color[i * 3] = 1; color[i * 3 + 1] = 1; color[i * 3 + 2] = 1;
  }
  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
  geo.setAttribute('aSize', new THREE.BufferAttribute(size, 1));
  geo.setAttribute('aAlpha', new THREE.BufferAttribute(alpha, 1));
  geo.setAttribute('aColor', new THREE.BufferAttribute(color, 3));
  const mat = new THREE.ShaderMaterial({
    uniforms: { uMap: { value: texture }, uScale: { value: 310.0 } },
    vertexShader: `
      attribute float aSize; attribute float aAlpha; attribute vec3 aColor;
      uniform float uScale; varying float vAlpha; varying vec3 vColor;
      void main() {
        vAlpha = aAlpha; vColor = aColor;
        vec4 mv = modelViewMatrix * vec4(position, 1.0);
        gl_PointSize = clamp(aSize * (uScale / max(1.5, -mv.z)), 2.0, 72.0);
        gl_Position = projectionMatrix * mv;
      }
    `,
    fragmentShader: `
      precision mediump float; uniform sampler2D uMap; varying float vAlpha; varying vec3 vColor;
      void main() {
        if (vAlpha <= 0.005) discard;
        vec4 tex = texture2D(uMap, gl_PointCoord);
        float a = tex.a * vAlpha;
        if (a <= 0.005) discard;
        gl_FragColor = vec4(tex.rgb * vColor, a);
      }
    `,
    transparent: true, depthWrite: false,
    blending: additive ? THREE.AdditiveBlending : THREE.NormalBlending
  });
  const points = new THREE.Points(geo, mat);
  points.frustumCulled = false;
  return { maxCount, pos, vel, life, maxLife, startSize, endSize, size, alpha, baseAlpha, color, geo, mat, points, cursor: 0 };
}

export function createParticleSystem(weather, track, quality = 'medium') {
  const group = new THREE.Group();
  const scale = quality === 'low' ? 0.58 : (quality === 'high' ? 1.25 : 0.90);
  const smokeTex = makeSmokeTexture();
  const glowTex = makeGlowTexture();

  let rainMesh = null, rainPositions = null;
  const rainCount = weather.rainIntensity > 0 ? Math.floor(200 * scale) : 0;
  if (rainCount > 0) {
    rainPositions = new Float32Array(rainCount * 6);
    for (let i = 0; i < rainCount; i++) {
      const rx = (Math.random() - 0.5) * 64, ry = Math.random() * 28, rz = (Math.random() - 0.5) * 64;
      rainPositions[i * 6] = rx; rainPositions[i * 6 + 1] = ry; rainPositions[i * 6 + 2] = rz;
      rainPositions[i * 6 + 3] = rx - 0.22; rainPositions[i * 6 + 4] = ry - 1.5; rainPositions[i * 6 + 5] = rz + 0.14;
    }
    const rGeo = new THREE.BufferGeometry();
    rGeo.setAttribute('position', new THREE.BufferAttribute(rainPositions, 3));
    rainMesh = new THREE.LineSegments(rGeo, new THREE.LineBasicMaterial({ color: 0xdbeafe, transparent: true, opacity: 0.44 }));
    rainMesh.frustumCulled = false;
    group.add(rainMesh);
  }

  // Skid-mark instanced ring buffer (1 single draw call!)
  const maxSkids = Math.floor(180 * scale);
  const skidGeo = new THREE.PlaneGeometry(0.32, 0.95);
  skidGeo.rotateX(-Math.PI / 2);
  const skidMat = new THREE.MeshBasicMaterial({ color: track.surface === 'dirt' ? 0x5c3c1e : 0x0b0d12, transparent: true, opacity: 0.45, depthWrite: false });
  const skidMesh = new THREE.InstancedMesh(skidGeo, skidMat, maxSkids);
  skidMesh.frustumCulled = false;
  const skidDummy = new THREE.Object3D();
  skidDummy.position.set(0, -999, 0);
  skidDummy.updateMatrix();
  for (let i = 0; i < maxSkids; i++) skidMesh.setMatrixAt(i, skidDummy.matrix);
  skidMesh.instanceMatrix.needsUpdate = true;
  let skidCursor = 0;
  group.add(skidMesh);

  const exhaustPool = createSoftPointPool(Math.floor(96 * scale), smokeTex, false);
  const dustPool = createSoftPointPool(Math.floor(80 * scale), smokeTex, false);
  const sparkPool = createSoftPointPool(Math.floor(48 * scale), glowTex, true);
  group.add(exhaustPool.points, dustPool.points, sparkPool.points);
  const isDirt = track.surface === 'dirt';

  function updatePool(pool, dtSec, gravity, drag, riseAccel) {
    let dirty = false;
    for (let i = 0; i < pool.maxCount; i++) {
      const l = pool.life[i];
      if (l > 0) {
        const nl = l - dtSec; pool.life[i] = nl;
        if (nl <= 0) { pool.pos[i * 3 + 1] = -999; pool.alpha[i] = 0; }
        else {
          const t = 1 - nl / Math.max(0.05, pool.maxLife[i]);
          const i3 = i * 3;
          pool.vel[i3] *= drag;
          pool.vel[i3 + 1] = (pool.vel[i3 + 1] + (riseAccel - gravity) * dtSec) * drag;
          pool.vel[i3 + 2] *= drag;
          pool.pos[i3] += pool.vel[i3] * dtSec;
          pool.pos[i3 + 1] += pool.vel[i3 + 1] * dtSec;
          pool.pos[i3 + 2] += pool.vel[i3 + 2] * dtSec;
          pool.size[i] = pool.startSize[i] + (pool.endSize[i] - pool.startSize[i]) * Math.pow(t, 0.72);
          const env = t < 0.14 ? (t / 0.14) : Math.pow(1 - (t - 0.14) / 0.86, 1.35);
          pool.alpha[i] = pool.baseAlpha[i] * Math.max(0, env);
        }
        dirty = true;
      }
    }
    if (dirty) {
      pool.geo.attributes.position.needsUpdate = true;
      pool.geo.attributes.aSize.needsUpdate = true;
      pool.geo.attributes.aAlpha.needsUpdate = true;
    }
  }

  return {
    group,
    emitSkid(x, y, z, yaw) {
      skidDummy.position.set(x, y + 0.045, z);
      skidDummy.rotation.set(0, yaw, 0);
      skidDummy.scale.set(1, 1, 1);
      skidDummy.updateMatrix();
      skidMesh.setMatrixAt(skidCursor, skidDummy.matrix);
      skidCursor = (skidCursor + 1) % maxSkids;
      skidMesh.instanceMatrix.needsUpdate = true;
    },
    emitExhaust(x, y, z, outVx, outVy, outVz, intensity = 0.5, tint = 'normal') {
      const i = exhaustPool.cursor++ % exhaustPool.maxCount, i3 = i * 3;
      exhaustPool.pos[i3] = x + (Math.random() - 0.5) * 0.08;
      exhaustPool.pos[i3 + 1] = y + (Math.random() - 0.5) * 0.06;
      exhaustPool.pos[i3 + 2] = z + (Math.random() - 0.5) * 0.08;
      exhaustPool.vel[i3] = outVx + (Math.random() - 0.5) * 0.7;
      exhaustPool.vel[i3 + 1] = outVy + 0.65 + Math.random() * 0.55;
      exhaustPool.vel[i3 + 2] = outVz + (Math.random() - 0.5) * 0.7;
      const lv = 0.42 + Math.random() * 0.46 + intensity * 0.25;
      exhaustPool.life[i] = lv; exhaustPool.maxLife[i] = lv;
      exhaustPool.startSize[i] = 0.30 + intensity * 0.24;
      exhaustPool.endSize[i] = 1.65 + intensity * 1.35;
      exhaustPool.baseAlpha[i] = tint === 'nitro' ? 0.56 : (tint === 'shift' ? 0.62 : (0.24 + intensity * 0.26));
      if (tint === 'nitro') { exhaustPool.color[i3] = 0.46; exhaustPool.color[i3 + 1] = 0.85; exhaustPool.color[i3 + 2] = 1.0; }
      else if (tint === 'shift') { exhaustPool.color[i3] = 0.42; exhaustPool.color[i3 + 1] = 0.38; exhaustPool.color[i3 + 2] = 0.36; }
      else { const sh = weather.id === 'night' ? 0.58 : (0.88 - intensity * 0.22); exhaustPool.color[i3] = sh; exhaustPool.color[i3 + 1] = sh * 1.01; exhaustPool.color[i3 + 2] = sh * 1.04; }
      exhaustPool.geo.attributes.aColor.needsUpdate = true;
    },
    emitDust(x, y, z, vx, vz, count = 1, kind = 'auto') {
      const isRainSpray = kind === 'spray';
      const useDirtColor = kind === 'dirt' || (kind === 'auto' && isDirt);
      for (let k = 0; k < count; k++) {
        const i = dustPool.cursor++ % dustPool.maxCount, i3 = i * 3;
        dustPool.pos[i3] = x + (Math.random() - 0.5) * 0.42;
        dustPool.pos[i3 + 1] = y + 0.14;
        dustPool.pos[i3 + 2] = z + (Math.random() - 0.5) * 0.42;
        dustPool.vel[i3] = vx * 0.16 + (Math.random() - 0.5) * 1.8;
        dustPool.vel[i3 + 1] = (isRainSpray ? 1.5 : 1.0) + Math.random() * 1.6;
        dustPool.vel[i3 + 2] = vz * 0.16 + (Math.random() - 0.5) * 1.8;
        const lv = isRainSpray ? (0.40 + Math.random() * 0.28) : (0.68 + Math.random() * 0.52);
        dustPool.life[i] = lv; dustPool.maxLife[i] = lv;
        dustPool.startSize[i] = isRainSpray ? 0.65 : 0.85;
        dustPool.endSize[i] = useDirtColor ? 4.2 : (isRainSpray ? 3.2 : 3.6);
        dustPool.baseAlpha[i] = useDirtColor ? 0.52 : (isRainSpray ? 0.32 : 0.42);
        if (useDirtColor) { dustPool.color[i3] = 0.78; dustPool.color[i3 + 1] = 0.59; dustPool.color[i3 + 2] = 0.39; }
        else if (isRainSpray) { dustPool.color[i3] = 0.80; dustPool.color[i3 + 1] = 0.88; dustPool.color[i3 + 2] = 0.96; }
        else { dustPool.color[i3] = 0.92; dustPool.color[i3 + 1] = 0.94; dustPool.color[i3 + 2] = 0.96; }
      }
      dustPool.geo.attributes.aColor.needsUpdate = true;
    },
    emitSparks(x, y, z, count = 12, colorHex = 0xffb347) {
      const r = ((colorHex >> 16) & 255) / 255, g = ((colorHex >> 8) & 255) / 255, b = (colorHex & 255) / 255;
      for (let k = 0; k < count; k++) {
        const i = sparkPool.cursor++ % sparkPool.maxCount, i3 = i * 3;
        sparkPool.pos[i3] = x; sparkPool.pos[i3 + 1] = y + 0.34; sparkPool.pos[i3 + 2] = z;
        sparkPool.vel[i3] = (Math.random() - 0.5) * 14;
        sparkPool.vel[i3 + 1] = 2.2 + Math.random() * 7.5;
        sparkPool.vel[i3 + 2] = (Math.random() - 0.5) * 14;
        const lv = 0.22 + Math.random() * 0.24;
        sparkPool.life[i] = lv; sparkPool.maxLife[i] = lv;
        sparkPool.startSize[i] = 0.65; sparkPool.endSize[i] = 0.14; sparkPool.baseAlpha[i] = 0.98;
        sparkPool.color[i3] = r; sparkPool.color[i3 + 1] = g; sparkPool.color[i3 + 2] = b;
      }
      sparkPool.geo.attributes.aColor.needsUpdate = true;
    },
    update(dtSec, focusPos) {
      if (rainMesh && focusPos) {
        rainMesh.position.set(focusPos.x, focusPos.y - 6, focusPos.z);
        for (let i = 0; i < rainCount; i++) {
          let ry = rainPositions[i * 6 + 1] - 34 * dtSec;
          if (ry < 0) ry += 28;
          rainPositions[i * 6 + 1] = ry; rainPositions[i * 6 + 4] = ry - 1.5;
        }
        rainMesh.geometry.attributes.position.needsUpdate = true;
      }
      updatePool(exhaustPool, dtSec, 0.0, 0.96, 1.35);
      updatePool(dustPool, dtSec, 0.0, 0.955, 0.75);
      updatePool(sparkPool, dtSec, 18.0, 0.985, 0.0);
    }
  };
}
