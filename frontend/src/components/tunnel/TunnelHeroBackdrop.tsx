import { useEffect, useRef } from 'react';
import { useCrickBroStore } from '../../store/useCrickBroStore';

/**
 * Lightweight ambient floodlight-haze & dust-mote stadium backdrop for The Tunnel hero.
 * Zero heavy WebGL setup; pauses gracefully under reducedMotion, lowPowerMode, or JSDOM.
 */
export function TunnelHeroBackdrop({
  leftTint,
  rightTint,
}: {
  leftTint: string;
  rightTint: string;
}) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    const isTestEnv =
      typeof navigator !== 'undefined' && navigator.userAgent.toLowerCase().includes('jsdom');
    if (isTestEnv || reducedMotion || lowPowerMode) return;

    const canvas = canvasRef.current;
    const ctx = canvas?.getContext('2d');
    if (!canvas || !ctx) return;

    const resize = () => {
      canvas.width = canvas.offsetWidth || 900;
      canvas.height = canvas.offsetHeight || 520;
    };
    resize();
    window.addEventListener('resize', resize);

    const motes = Array.from({ length: 42 }, () => ({
      x: Math.random() * canvas.width,
      y: Math.random() * canvas.height,
      r: 0.8 + Math.random() * 1.4,
      vy: -0.15 - Math.random() * 0.25,
      vx: (Math.random() - 0.5) * 0.18,
      a: 0.14 + Math.random() * 0.25,
    }));

    let rafId = 0;
    const render = () => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      for (const m of motes) {
        m.x += m.vx;
        m.y += m.vy;
        if (m.y < -4) m.y = canvas.height + 4;
        if (m.x < -4) m.x = canvas.width + 4;
        if (m.x > canvas.width + 4) m.x = -4;

        ctx.beginPath();
        ctx.arc(m.x, m.y, m.r, 0, Math.PI * 2);
        ctx.fillStyle = `rgba(255, 240, 200, ${m.a})`;
        ctx.fill();
      }
      rafId = window.requestAnimationFrame(render);
    };
    rafId = window.requestAnimationFrame(render);

    return () => {
      window.cancelAnimationFrame(rafId);
      window.removeEventListener('resize', resize);
    };
  }, [reducedMotion, lowPowerMode]);

  return (
    <div className="pointer-events-none absolute inset-0 overflow-hidden" aria-hidden="true">
      {/* Dual Team-Color Floodlight Bleeds */}
      <div
        className="absolute -top-24 -left-16 w-[440px] h-[440px] rounded-full blur-3xl opacity-25"
        style={{ background: `radial-gradient(circle, ${leftTint} 0%, transparent 70%)` }}
      />
      <div
        className="absolute -bottom-24 -right-12 w-[420px] h-[420px] rounded-full blur-3xl opacity-20"
        style={{ background: `radial-gradient(circle, ${rightTint} 0%, transparent 70%)` }}
      />

      {/* Overhead Stadium Floodlight Beams */}
      <svg
        viewBox="0 0 1200 600"
        preserveAspectRatio="xMidYMid slice"
        className="absolute inset-0 w-full h-full opacity-35"
      >
        <defs>
          <linearGradient id="tunnel-beam-l" x1="0" y1="0" x2="0.4" y2="1">
            <stop offset="0%" stopColor="#F5F3EA" stopOpacity="0.14" />
            <stop offset="100%" stopColor="#F5F3EA" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="tunnel-beam-r" x1="1" y1="0" x2="0.6" y2="1">
            <stop offset="0%" stopColor="#F5F3EA" stopOpacity="0.12" />
            <stop offset="100%" stopColor="#F5F3EA" stopOpacity="0" />
          </linearGradient>
        </defs>
        <polygon points="180,0 320,0 590,600 90,600" fill="url(#tunnel-beam-l)" />
        <polygon points="880,0 1020,0 1110,600 610,600" fill="url(#tunnel-beam-r)" />
        {/* Stadium Tier Horizon Ring */}
        <ellipse
          cx="600"
          cy="560"
          rx="580"
          ry="130"
          fill="none"
          stroke="#F5F3EA"
          strokeOpacity="0.08"
          strokeWidth="1.5"
        />
      </svg>

      {!reducedMotion && !lowPowerMode && (
        <canvas ref={canvasRef} className="absolute inset-0 w-full h-full" />
      )}
    </div>
  );
}
