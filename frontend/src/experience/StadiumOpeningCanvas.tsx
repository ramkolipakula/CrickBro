import { useEffect, useMemo, useRef, type MutableRefObject } from 'react';
import { Canvas, useFrame, useThree } from '@react-three/fiber';
import { Bloom, ChromaticAberration, EffectComposer } from '@react-three/postprocessing';
import * as THREE from 'three';

export interface OpeningDirectorState {
  coldLight: number;
  seamGlow: number;
  rimPulse: number;
  camX: number;
  camY: number;
  camZ: number;
  lookX: number;
  lookY: number;
  lookZ: number;
  ballX: number;
  ballY: number;
  ballZ: number;
  ballScale: number;
  ballSpin: number;
  bank1: number;
  bank2: number;
  bank3: number;
  bank4: number;
  crowdIntensity: number;
  sparkBurst: number;
  chromaticSplit: number;
}

function createLeatherTexture(): THREE.CanvasTexture {
  const canvas = document.createElement('canvas');
  canvas.width = 256;
  canvas.height = 256;
  const ctx = canvas.getContext('2d');
  if (ctx) {
    ctx.fillStyle = '#7e0c14';
    ctx.fillRect(0, 0, 256, 256);
    for (let i = 0; i < 3600; i++) {
      const x = Math.random() * 256;
      const y = Math.random() * 256;
      const shade = Math.random() > 0.5 ? 'rgba(255,220,210,0.06)' : 'rgba(10,0,0,0.16)';
      ctx.fillStyle = shade;
      ctx.fillRect(x, y, 2, 2);
    }
  }
  const tex = new THREE.CanvasTexture(canvas);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  return tex;
}

function CricketBallMesh({ directorRef }: { directorRef: MutableRefObject<OpeningDirectorState> }) {
  const groupRef = useRef<THREE.Group>(null);
  const seamMatRef = useRef<THREE.MeshStandardMaterial>(null);
  const leatherTex = useMemo(() => createLeatherTexture(), []);

  useEffect(() => {
    return () => leatherTex.dispose();
  }, [leatherTex]);

  const stitches = useMemo(() => {
    const items: Array<{ pos: [number, number, number]; rot: [number, number, number] }> = [];
    const count = 36;
    for (let i = 0; i < count; i++) {
      const a = (i / count) * Math.PI * 2;
      const r = 0.51;
      items.push({
        pos: [Math.cos(a) * r, Math.sin(a) * r, 0],
        rot: [0, 0, a],
      });
    }
    return items;
  }, []);

  useFrame((_, delta) => {
    const d = directorRef.current;
    if (groupRef.current) {
      groupRef.current.position.set(d.ballX, d.ballY, d.ballZ);
      groupRef.current.scale.setScalar(d.ballScale);
      groupRef.current.rotation.y += delta * d.ballSpin;
      groupRef.current.rotation.x += delta * (d.ballSpin * 0.35);
    }
    if (seamMatRef.current) {
      seamMatRef.current.emissiveIntensity = 0.35 + d.seamGlow * 1.45 + d.rimPulse * 1.1;
    }
  });

  return (
    <group ref={groupRef}>
      {/* Leather Sphere */}
      <mesh castShadow receiveShadow>
        <sphereGeometry args={[0.5, 48, 48]} />
        <meshPhysicalMaterial
          map={leatherTex}
          bumpMap={leatherTex}
          bumpScale={0.015}
          color="#9E101B"
          roughness={0.38}
          metalness={0.08}
          clearcoat={0.55}
          clearcoatRoughness={0.28}
        />
      </mesh>

      {/* Primary Raised Seam Ridge */}
      <mesh rotation={[Math.PI / 2, 0, 0]}>
        <torusGeometry args={[0.5, 0.018, 10, 64]} />
        <meshStandardMaterial
          ref={seamMatRef}
          color="#F5F3EA"
          emissive="#E8B84A"
          emissiveIntensity={0.4}
          roughness={0.5}
        />
      </mesh>

      {/* Twin Hand-Stitched Seam Tracks */}
      <group rotation={[Math.PI / 2, 0, 0]}>
        {stitches.map((s, idx) => (
          <mesh key={idx} position={[s.pos[0], s.pos[1], 0.022]} rotation={s.rot}>
            <boxGeometry args={[0.026, 0.014, 0.01]} />
            <meshStandardMaterial color="#F5F3EA" emissive="#F5F3EA" emissiveIntensity={0.5} />
          </mesh>
        ))}
        {stitches.map((s, idx) => (
          <mesh key={`b-${idx}`} position={[s.pos[0], s.pos[1], -0.022]} rotation={s.rot}>
            <boxGeometry args={[0.026, 0.014, 0.01]} />
            <meshStandardMaterial color="#F5F3EA" emissive="#F5F3EA" emissiveIntensity={0.5} />
          </mesh>
        ))}
      </group>
    </group>
  );
}

function DustMotes({ directorRef }: { directorRef: MutableRefObject<OpeningDirectorState> }) {
  const pointsRef = useRef<THREE.Points>(null);
  const matRef = useRef<THREE.PointsMaterial>(null);

  const positions = useMemo(() => {
    const count = 220;
    const arr = new Float32Array(count * 3);
    for (let i = 0; i < count; i++) {
      arr[i * 3] = (Math.random() - 0.5) * 6.5;
      arr[i * 3 + 1] = (Math.random() - 0.5) * 5.0;
      arr[i * 3 + 2] = (Math.random() - 0.5) * 14 - 4;
    }
    return arr;
  }, []);

  useFrame((state, delta) => {
    const d = directorRef.current;
    if (pointsRef.current) {
      pointsRef.current.rotation.y += delta * 0.03;
      pointsRef.current.position.y = Math.sin(state.clock.elapsedTime * 0.4) * 0.08;
    }
    if (matRef.current) {
      matRef.current.opacity = Math.min(0.75, d.coldLight * 0.65);
    }
  });

  return (
    <points ref={pointsRef}>
      <bufferGeometry>
        <bufferAttribute attach="attributes-position" args={[positions, 3]} />
      </bufferGeometry>
      <pointsMaterial
        ref={matRef}
        color="#FFF0C8"
        size={0.035}
        transparent
        opacity={0}
        depthWrite={false}
      />
    </points>
  );
}

function StadiumCrowdLights({ directorRef }: { directorRef: MutableRefObject<OpeningDirectorState> }) {
  const meshRef = useRef<THREE.InstancedMesh>(null);
  const matRef = useRef<THREE.MeshBasicMaterial>(null);
  const count = 2400;

  const { transforms, phases } = useMemo(() => {
    const dummy = new THREE.Object3D();
    const matrices: THREE.Matrix4[] = [];
    const ph = new Float32Array(count);

    for (let i = 0; i < count; i++) {
      const tier = i % 3;
      const angle = (i / count) * Math.PI * 2 + (Math.random() - 0.5) * 0.06;
      const radius = 24 + tier * 3.8 + (Math.random() - 0.5) * 1.4;
      const y = 1.6 + tier * 2.1 + (Math.random() - 0.5) * 0.7;

      dummy.position.set(Math.cos(angle) * radius, y, Math.sin(angle) * radius - 16);
      dummy.scale.setScalar(0.06 + Math.random() * 0.05);
      dummy.updateMatrix();
      matrices.push(dummy.matrix.clone());
      ph[i] = Math.random() * Math.PI * 2;
    }
    return { transforms: matrices, phases: ph };
  }, []);

  useEffect(() => {
    const mesh = meshRef.current;
    if (!mesh) return;
    transforms.forEach((m, i) => mesh.setMatrixAt(i, m));
    mesh.instanceMatrix.needsUpdate = true;
  }, [transforms]);

  useFrame((state) => {
    const d = directorRef.current;
    if (matRef.current) {
      const pulse = 0.85 + Math.sin(state.clock.elapsedTime * 7.5 + phases[0]) * 0.15;
      matRef.current.opacity = d.crowdIntensity * 0.85 * pulse;
    }
  });

  return (
    <instancedMesh ref={meshRef} args={[undefined, undefined, count]}>
      <sphereGeometry args={[1, 4, 4]} />
      <meshBasicMaterial ref={matRef} color="#FFF0C8" transparent opacity={0} />
    </instancedMesh>
  );
}

function FloodlightBanks({ directorRef }: { directorRef: MutableRefObject<OpeningDirectorState> }) {
  const towerPositions: Array<[number, number, number]> = [
    [-18, 12.5, -28],
    [-6.5, 13.5, -34],
    [6.5, 13.5, -34],
    [18, 12.5, -28],
  ];

  const lightRefs = useRef<Array<THREE.PointLight | null>>([]);
  const panelRefs = useRef<Array<THREE.MeshStandardMaterial | null>>([]);

  useFrame(() => {
    const d = directorRef.current;
    const banks = [d.bank1, d.bank2, d.bank3, d.bank4];
    banks.forEach((val, idx) => {
      const light = lightRefs.current[idx];
      const mat = panelRefs.current[idx];
      if (light) light.intensity = val * 45;
      if (mat) mat.emissiveIntensity = val * 4.2;
    });
  });

  return (
    <group>
      {towerPositions.map((pos, idx) => (
        <group key={idx} position={pos}>
          {/* Tower mast */}
          <mesh position={[0, -6.5, 0]}>
            <cylinderGeometry args={[0.16, 0.28, 13, 8]} />
            <meshStandardMaterial color="#0A1012" roughness={0.8} />
          </mesh>
          {/* Floodlight head */}
          <mesh>
            <boxGeometry args={[3.4, 1.35, 0.3]} />
            <meshStandardMaterial
              ref={(el) => {
                panelRefs.current[idx] = el;
              }}
              color="#1A2224"
              emissive="#F5F3EA"
              emissiveIntensity={0}
            />
          </mesh>
          <pointLight
            ref={(el) => {
              lightRefs.current[idx] = el;
            }}
            color="#F5F3EA"
            intensity={0}
            distance={65}
            decay={1.4}
          />
        </group>
      ))}
    </group>
  );
}

function PitchAndSparks({ directorRef }: { directorRef: MutableRefObject<OpeningDirectorState> }) {
  const pitchMatRef = useRef<THREE.MeshStandardMaterial>(null);
  const sparkRef = useRef<THREE.Points>(null);
  const sparkMatRef = useRef<THREE.PointsMaterial>(null);

  const sparkPositions = useMemo(() => {
    const count = 110;
    const arr = new Float32Array(count * 3);
    for (let i = 0; i < count; i++) {
      arr[i * 3] = (Math.random() - 0.5) * 1.2;
      arr[i * 3 + 1] = (Math.random() - 0.5) * 1.2;
      arr[i * 3 + 2] = (Math.random() - 0.5) * 2.4;
    }
    return arr;
  }, []);

  useFrame((_, delta) => {
    const d = directorRef.current;
    if (pitchMatRef.current) {
      pitchMatRef.current.opacity = Math.min(0.85, (d.bank1 + d.bank2) * 0.4);
    }
    if (sparkRef.current && sparkMatRef.current) {
      sparkRef.current.position.set(d.ballX, d.ballY, d.ballZ);
      sparkRef.current.rotation.z += delta * 2.5;
      sparkMatRef.current.opacity = d.sparkBurst;
    }
  });

  return (
    <group>
      {/* Night Turf Outfield Plane */}
      <mesh rotation={[-Math.PI / 2, 0, 0]} position={[0, -1.65, -14]}>
        <circleGeometry args={[36, 48]} />
        <meshStandardMaterial color="#07130D" roughness={0.95} />
      </mesh>

      {/* 22-Yard Pitch Strip */}
      <mesh rotation={[-Math.PI / 2, 0, 0]} position={[0, -1.62, -10]}>
        <planeGeometry args={[3.1, 22]} />
        <meshStandardMaterial ref={pitchMatRef} color="#1C291E" roughness={0.85} transparent opacity={0} />
      </mesh>

      {/* Batter's End Stumps Silhouette */}
      <group position={[0, -1.15, -20.5]}>
        {[-0.14, 0, 0.14].map((x, i) => (
          <mesh key={i} position={[x, 0, 0]}>
            <cylinderGeometry args={[0.018, 0.018, 0.9, 8]} />
            <meshStandardMaterial color="#E8B84A" emissive="#E8B84A" emissiveIntensity={0.4} />
          </mesh>
        ))}
      </group>

      {/* Six-Impact Spark Trail */}
      <points ref={sparkRef}>
        <bufferGeometry>
          <bufferAttribute attach="attributes-position" args={[sparkPositions, 3]} />
        </bufferGeometry>
        <pointsMaterial
          ref={sparkMatRef}
          color="#E8B84A"
          size={0.075}
          transparent
          opacity={0}
          depthWrite={false}
        />
      </points>
    </group>
  );
}

function SceneRig({ directorRef }: { directorRef: MutableRefObject<OpeningDirectorState> }) {
  const { camera } = useThree();
  const coldLightRef = useRef<THREE.SpotLight>(null);
  const rimLightRef = useRef<THREE.PointLight>(null);
  const aberrationOffset = useMemo(() => new THREE.Vector2(0, 0), []);

  useFrame(() => {
    const d = directorRef.current;
    camera.position.set(d.camX, d.camY, d.camZ);
    camera.lookAt(d.lookX, d.lookY, d.lookZ);

    if (coldLightRef.current) {
      coldLightRef.current.intensity = d.coldLight * 24;
    }
    if (rimLightRef.current) {
      rimLightRef.current.intensity = (0.4 + d.rimPulse * 4.5) * d.coldLight;
    }
    aberrationOffset.set(d.chromaticSplit * 0.004, d.chromaticSplit * 0.002);
  });

  return (
    <>
      <color attach="background" args={['#020406']} />
      <fog attach="fog" args={['#020406', 14, 52]} />

      {/* Single Cold Overhead Light */}
      <spotLight
        ref={coldLightRef}
        position={[0.4, 5.5, 2.2]}
        angle={0.42}
        penumbra={0.85}
        intensity={0}
        color="#DCEBFF"
      />

      {/* Crimson / Warm Rim Light Synced to Heartbeat */}
      <pointLight ref={rimLightRef} position={[-1.8, -0.4, 1.4]} intensity={0} color="#D92330" />

      <CricketBallMesh directorRef={directorRef} />
      <DustMotes directorRef={directorRef} />
      <FloodlightBanks directorRef={directorRef} />
      <StadiumCrowdLights directorRef={directorRef} />
      <PitchAndSparks directorRef={directorRef} />

      <EffectComposer>
        <Bloom intensity={0.75} luminanceThreshold={0.75} mipmapBlur />
        <ChromaticAberration offset={aberrationOffset} radialModulation={false} modulationOffset={0.15} />
      </EffectComposer>
    </>
  );
}

export function StadiumOpeningCanvas({
  directorRef,
  onReady,
}: {
  directorRef: MutableRefObject<OpeningDirectorState>;
  onReady?: () => void;
}) {
  return (
    <Canvas
      dpr={[1, 1.75]}
      camera={{ fov: 42, near: 0.1, far: 100, position: [0, 0.2, 5.2] }}
      gl={{ antialias: true, powerPreference: 'high-performance' }}
      onCreated={() => onReady?.()}
      className="w-full h-full"
    >
      <SceneRig directorRef={directorRef} />
    </Canvas>
  );
}
