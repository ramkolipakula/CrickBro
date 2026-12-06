import { useRef } from 'react';
import { Canvas, useFrame } from '@react-three/fiber';
import { OrbitControls } from '@react-three/drei';
import * as THREE from 'three';

function TrophySculpture({
  color,
  unlocked,
}: {
  color: string;
  unlocked: boolean;
}) {
  const groupRef = useRef<THREE.Group>(null);

  useFrame((_, delta) => {
    if (groupRef.current) {
      groupRef.current.rotation.y += delta * (unlocked ? 0.55 : 0.15);
    }
  });

  const emissiveIntensity = unlocked ? 0.45 : 0.05;
  const opacity = unlocked ? 1 : 0.45;

  return (
    <group ref={groupRef} position={[0, -0.35, 0]}>
      {/* Pedestal */}
      <mesh position={[0, -0.65, 0]}>
        <cylinderGeometry args={[0.58, 0.72, 0.28, 24]} />
        <meshStandardMaterial color="#10181B" roughness={0.5} metalness={0.5} />
      </mesh>
      {/* Stem */}
      <mesh position={[0, -0.2, 0]}>
        <cylinderGeometry args={[0.14, 0.22, 0.65, 16]} />
        <meshStandardMaterial
          color={color}
          emissive={color}
          emissiveIntensity={emissiveIntensity}
          metalness={0.85}
          roughness={0.22}
          transparent
          opacity={opacity}
        />
      </mesh>
      {/* Cup Bowl */}
      <mesh position={[0, 0.42, 0]}>
        <cylinderGeometry args={[0.56, 0.22, 0.72, 24, 1, true]} />
        <meshStandardMaterial
          color={color}
          emissive={color}
          emissiveIntensity={emissiveIntensity}
          metalness={0.9}
          roughness={0.18}
          side={THREE.DoubleSide}
          transparent
          opacity={opacity}
        />
      </mesh>
      {/* Floating Seam Core */}
      <mesh position={[0, 0.96, 0]}>
        <sphereGeometry args={[0.24, 24, 24]} />
        <meshStandardMaterial
          color={unlocked ? '#B3121E' : '#3A4240'}
          emissive={unlocked ? color : '#000000'}
          emissiveIntensity={unlocked ? 0.3 : 0}
          roughness={0.35}
        />
      </mesh>
    </group>
  );
}

export function TrophyCabinetCanvas({
  color,
  unlocked,
}: {
  color: string;
  unlocked: boolean;
}) {
  return (
    <Canvas
      dpr={[1, 1.5]}
      camera={{ position: [0, 0.4, 3.2], fov: 40 }}
      className="w-full h-full"
    >
      <color attach="background" args={['#05080A']} />
      <ambientLight intensity={0.45} />
      <spotLight position={[2.2, 3.6, 2.8]} intensity={32} color="#F5F3EA" angle={0.5} penumbra={0.8} />
      <pointLight position={[-2, 1.2, 1.5]} intensity={10} color={color} />
      <TrophySculpture color={color} unlocked={unlocked} />
      <OrbitControls enableZoom={false} enablePan={false} />
    </Canvas>
  );
}
