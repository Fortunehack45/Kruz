import React, { useEffect, useLayoutEffect, useRef } from 'react';
import * as THREE from 'three';

export interface KruzPrismGlassCanvasProps {
  width: number;
  height: number;
  /** Deterministic animation progress in [0, 1] driven directly by Remotion frame */
  progress: number;
  style?: React.CSSProperties;
}

const PRISM_VERTEX_SHADER = /* glsl */ `
  varying vec3 vNormalView;
  varying vec3 vViewPos;
  varying vec3 vWorldPos;
  varying vec3 vLocalPos;

  void main() {
    vLocalPos = position;
    vec4 mvPos = modelViewMatrix * vec4(position, 1.0);
    vViewPos = -mvPos.xyz;
    vNormalView = normalize(normalMatrix * normal);
    vec4 worldPos = modelMatrix * vec4(position, 1.0);
    vWorldPos = worldPos.xyz;
    gl_Position = projectionMatrix * mvPos;
  }
`;

const PRISM_FRAGMENT_SHADER = /* glsl */ `
  uniform float uPhase;
  uniform float uSweep;
  varying vec3 vNormalView;
  varying vec3 vViewPos;
  varying vec3 vWorldPos;
  varying vec3 vLocalPos;

  // Spectral palette helper: cool cyan -> pure white -> magenta -> warm amber prism edge
  vec3 prismPalette(float t) {
    vec3 a = vec3(0.58, 0.62, 0.72);
    vec3 b = vec3(0.42, 0.38, 0.32);
    vec3 c = vec3(1.0, 1.0, 1.0);
    vec3 d = vec3(0.00, 0.33, 0.67);
    return a + b * cos(6.28318 * (c * t + d));
  }

  void main() {
    vec3 N = normalize(vNormalView);
    vec3 V = normalize(vViewPos);
    float ndv = clamp(dot(N, V), 0.0, 1.0);

    // Strong glass Fresnel rim & crisp icy edge highlights (Framer step_6_shot_1)
    float fresnel = pow(1.0 - ndv, 2.0);
    float sharpRim = pow(1.0 - ndv, 4.2);

    // Sculptural studio softbox directions
    vec3 L1 = normalize(vec3(sin(uSweep) * 0.9, 0.85, 0.62));
    vec3 L2 = normalize(vec3(-0.78, 0.52, 0.48));
    vec3 L3 = normalize(vec3(cos(uSweep * 1.15) * 0.65, -0.75, 0.40));

    vec3 H1 = normalize(L1 + V);
    vec3 H2 = normalize(L2 + V);
    vec3 H3 = normalize(L3 + V);

    float spec1 = pow(max(dot(N, H1), 0.0), 26.0);
    float spec2 = pow(max(dot(N, H2), 0.0), 14.0);
    float spec3 = pow(max(dot(N, H3), 0.0), 38.0);

    // RGB Chromatic Dispersion shifted by normal refraction angle
    vec3 R = refract(-V, N, 0.60);
    vec3 G = refract(-V, N, 0.67);
    vec3 B = refract(-V, N, 0.76);

    float bandCoord = (vLocalPos.x * 0.022 + vLocalPos.y * 0.026) + uPhase * 1.4;
    float waveR = 0.5 + 0.5 * sin(bandCoord * 7.2 + R.x * 5.0 + R.y * 2.8);
    float waveG = 0.5 + 0.5 * sin(bandCoord * 7.2 + G.x * 5.0 + G.y * 2.8 + 1.15);
    float waveB = 0.5 + 0.5 * sin(bandCoord * 7.2 + B.x * 5.0 + B.y * 2.8 + 2.35);

    vec3 dispersed = vec3(waveR, waveG, waveB);
    vec3 spectral = prismPalette(fresnel * 1.2 + bandCoord * 0.52 + R.x * 0.65);

    // Bright dual caustic ribbons sweeping across the crystal face & apex
    float causticCoord = (vLocalPos.x * 0.028 + vLocalPos.y * 0.032) - (uSweep * 0.55);
    float causticWide = exp(-pow(causticCoord * 1.65, 2.0));
    float causticSharp = exp(-pow((causticCoord - 0.18) * 4.4, 2.0));
    float causticCounter = exp(-pow(((vLocalPos.x * 0.026 - vLocalPos.y * 0.028) + uSweep * 0.35) * 3.8, 2.0));

    // Luminous prism palette (matching Framer step_6_shot_1 chromatic crystal!)
    vec3 iceCore = vec3(0.18, 0.24, 0.36);
    vec3 cyanEdge = vec3(0.18, 0.96, 1.0);
    vec3 magentaEdge = vec3(1.0, 0.16, 0.76);
    vec3 electricWhite = vec3(1.0, 1.0, 1.0);

    float sideBevel = smoothstep(0.08, 0.78, 1.0 - abs(N.z));
    float apexBloom = smoothstep(-2.0, 38.0, vLocalPos.y);

    vec3 col = iceCore * (0.38 + 0.5 * (1.0 - ndv));
    col += mix(cyanEdge, electricWhite, smoothstep(0.3, 0.9, waveB)) * (fresnel * 1.15 + sideBevel * 0.95);
    col += magentaEdge * smoothstep(0.28, 0.92, waveR) * (fresnel * 1.05 + apexBloom * 0.68 + sideBevel * 0.55);
    col += spectral * dispersed * (0.36 + 0.68 * fresnel);

    // Crisp bright caustics & mirror rim highlights
    col += electricWhite * (causticWide * 0.42 + causticSharp * 0.88 + causticCounter * 0.52);
    col += electricWhite * (spec1 * 1.55 + spec3 * 1.15 + sharpRim * 1.35);
    col += cyanEdge * spec2 * 0.85;

    // Upper crystal apex frosted flare
    col += mix(cyanEdge, electricWhite, 0.55) * apexBloom * (0.28 + 0.45 * fresnel);

    // Keep center subtly translucent while bevels, apex, and caustics glow brightly
    float alpha = clamp(0.30 + fresnel * 0.72 + sideBevel * 0.52 + causticSharp * 0.58 + causticWide * 0.28 + spec1 * 0.65, 0.0, 0.98);
    gl_FragColor = vec4(col, alpha);
  }
`;

export const KruzPrismGlassCanvas: React.FC<KruzPrismGlassCanvasProps> = ({
  width,
  height,
  progress,
  style,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const stateRef = useRef<{
    renderer: THREE.WebGLRenderer;
    scene: THREE.Scene;
    camera: THREE.PerspectiveCamera;
    group: THREE.Group;
    shaderMat: THREE.ShaderMaterial;
  } | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;

    const renderer = new THREE.WebGLRenderer({
      canvas,
      alpha: true,
      antialias: true,
      preserveDrawingBuffer: true,
      premultipliedAlpha: false,
    });
    renderer.setSize(width, height, false);
    renderer.setClearColor(0x000000, 0);
    renderer.toneMapping = THREE.ACESFilmicToneMapping;
    renderer.toneMappingExposure = 1.08;

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(32, width / height, 0.1, 1000);
    camera.position.set(0, 2, 168);

    // Exact official Kruz body centered at (50, 52), flipped Y for Three.js
    const tri = new THREE.Shape();
    tri.moveTo(-5.2, 33.2);
    tri.quadraticCurveTo(0, 42.0, 5.2, 33.2);
    tri.lineTo(39.2, -26.6);
    tri.quadraticCurveTo(44.2, -35.3, 34.2, -35.3);
    tri.lineTo(-34.2, -35.3);
    tri.quadraticCurveTo(-44.2, -35.3, -39.2, -26.6);
    tri.closePath();

    const bodyGeo = new THREE.ExtrudeGeometry(tri, {
      depth: 11.5,
      bevelEnabled: true,
      bevelThickness: 3.1,
      bevelSize: 2.3,
      bevelSegments: 14,
      curveSegments: 64,
    });
    bodyGeo.translate(0, 0, -5.75);
    bodyGeo.computeVertexNormals();

    // Official refined 4.2x9.2 eyes at (-6.3, 10.2) and (+6.3, 10.2)
    const pill = new THREE.Shape();
    const hw = 2.1;
    const hh = 4.6;
    const r = 2.1;
    pill.moveTo(-hw + r, -hh);
    pill.lineTo(hw - r, -hh);
    pill.quadraticCurveTo(hw, -hh, hw, -hh + r);
    pill.lineTo(hw, hh - r);
    pill.quadraticCurveTo(hw, hh, hw - r, hh);
    pill.lineTo(-hw + r, hh);
    pill.quadraticCurveTo(-hw, hh, -hw, hh - r);
    pill.lineTo(-hw, -hh + r);
    pill.quadraticCurveTo(-hw, -hh, -hw + r, -hh);

    const eyeGeo = new THREE.ExtrudeGeometry(pill, {
      depth: 2.2,
      bevelEnabled: true,
      bevelThickness: 0.65,
      bevelSize: 0.45,
      bevelSegments: 8,
      curveSegments: 28,
    });
    eyeGeo.computeVertexNormals();

    const shaderMat = new THREE.ShaderMaterial({
      vertexShader: PRISM_VERTEX_SHADER,
      fragmentShader: PRISM_FRAGMENT_SHADER,
      uniforms: {
        uPhase: { value: 0 },
        uSweep: { value: 0 },
      },
      transparent: true,
      depthWrite: true,
      side: THREE.FrontSide,
    });

    const eyeMat = new THREE.MeshBasicMaterial({
      color: new THREE.Color('#FFFFFF'),
      transparent: true,
      opacity: 0.96,
    });

    // Subtle crisp bright wireframe outline inside the prism for architectural polish
    const edgeGeo = new THREE.EdgesGeometry(bodyGeo, 28);
    const edgeMat = new THREE.LineBasicMaterial({
      color: 0xffffff,
      transparent: true,
      opacity: 0.22,
    });

    const group = new THREE.Group();
    const bodyMesh = new THREE.Mesh(bodyGeo, shaderMat);
    const edgeLines = new THREE.LineSegments(edgeGeo, edgeMat);

    const eyeLeft = new THREE.Mesh(eyeGeo, eyeMat);
    eyeLeft.position.set(-6.3, 10.2, 8.2);
    eyeLeft.rotation.z = (-23 * Math.PI) / 180;

    const eyeRight = new THREE.Mesh(eyeGeo, eyeMat);
    eyeRight.position.set(6.3, 10.2, 8.2);
    eyeRight.rotation.z = (23 * Math.PI) / 180;

    group.add(bodyMesh, edgeLines, eyeLeft, eyeRight);
    scene.add(group);

    stateRef.current = { renderer, scene, camera, group, shaderMat };

    // Initial render
    renderer.render(scene, camera);

    return () => {
      bodyGeo.dispose();
      eyeGeo.dispose();
      edgeGeo.dispose();
      shaderMat.dispose();
      eyeMat.dispose();
      edgeMat.dispose();
      renderer.dispose();
      stateRef.current = null;
    };
  }, [width, height]);

  useLayoutEffect(() => {
    const st = stateRef.current;
    if (!st) return;

    const p = Math.max(0, Math.min(1, progress));
    st.shaderMat.uniforms.uPhase.value = p;
    st.shaderMat.uniforms.uSweep.value = -0.85 + p * 2.4;

    // Graceful sculptural 3/4 hero rotation showing thick prism bevels & catching full dispersion
    st.group.rotation.y = Math.sin(p * Math.PI * 1.35 - 0.52) * 0.56;
    st.group.rotation.x = Math.cos(p * Math.PI * 1.1) * 0.16 + 0.06;
    st.group.rotation.z = Math.sin(p * Math.PI) * 0.05;
    st.group.position.y = Math.sin(p * Math.PI * 2.0) * 2.4;

    st.renderer.render(st.scene, st.camera);
  }, [progress]);

  return (
    <canvas
      ref={canvasRef}
      width={width}
      height={height}
      style={{
        width,
        height,
        display: 'block',
        ...style,
      }}
    />
  );
};
