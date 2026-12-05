import { useEffect, useRef, useState } from 'react';
import { useCrickBroStore } from '../store/useCrickBroStore';

interface TrailDot {
  x: number;
  y: number;
  vx: number;
  vy: number;
  life: number;
}

/**
 * Precision Cricket Seam Reticle Cursor:
 * - Instant 1:1 central pinpoint + crimson leather ball core (zero input lag)
 * - Smooth outer Floodlight-White seam ring that expands into an Electric-Cyan bat-swing arc on interactive controls
 * - Automatically yields to native text cursor over inputs/textareas and disables on touch pointers or low-power/reduced-motion
 */
export function CustomCursor() {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const customCursorEnabled = useCrickBroStore((s) => s.customCursorEnabled);
  const [capable, setCapable] = useState(false);

  const coreRef = useRef<HTMLDivElement>(null);
  const ringRef = useRef<HTMLDivElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const isTestEnv = navigator.userAgent.toLowerCase().includes('jsdom');
    const finePointer = window.matchMedia('(any-pointer: fine)').matches;
    const shouldEnable = !isTestEnv && finePointer && customCursorEnabled && !reducedMotion && !lowPowerMode;
    setCapable(shouldEnable);

    if (!shouldEnable) {
      document.body.classList.remove('cb-custom-cursor-active');
    }

    return () => {
      document.body.classList.remove('cb-custom-cursor-active');
    };
  }, [customCursorEnabled, reducedMotion, lowPowerMode]);

  useEffect(() => {
    if (!capable) return;

    const canvas = canvasRef.current;
    const ctx = canvas?.getContext('2d') ?? null;

    const resize = () => {
      if (!canvas) return;
      canvas.width = window.innerWidth;
      canvas.height = window.innerHeight;
    };
    resize();
    window.addEventListener('resize', resize);

    let targetX = -100;
    let targetY = -100;
    let ringX = -100;
    let ringY = -100;
    let angle = 0;
    let isInteractive = false;
    let isTextField = false;
    let isPressed = false;
    let visible = false;
    const trail: TrailDot[] = [];

    const onPointerMove = (e: PointerEvent) => {
      // Yield cleanly if user taps with touch/pen
      if (e.pointerType === 'touch') {
        visible = false;
        document.body.classList.remove('cb-custom-cursor-active');
        return;
      }

      if (!visible) {
        ringX = e.clientX;
        ringY = e.clientY;
        document.body.classList.add('cb-custom-cursor-active');
      }
      visible = true;

      const dx = e.clientX - targetX;
      const dy = e.clientY - targetY;
      targetX = e.clientX;
      targetY = e.clientY;

      const speed = Math.hypot(dx, dy);
      if (speed > 6 && trail.length < 22) {
        trail.push({
          x: targetX,
          y: targetY,
          vx: -dx * 0.06 + (Math.random() - 0.5) * 0.5,
          vy: -dy * 0.06 + (Math.random() - 0.5) * 0.5,
          life: 1,
        });
      }

      const targetEl = e.target as HTMLElement | null;
      isTextField = Boolean(targetEl?.closest('input, textarea, select, [contenteditable="true"]'));
      isInteractive =
        !isTextField &&
        Boolean(targetEl?.closest('a, button, [role="button"], [data-cursor="action"]'));
    };

    const onDown = () => {
      isPressed = true;
    };
    const onUp = () => {
      isPressed = false;
    };
    const onLeave = () => {
      visible = false;
    };

    window.addEventListener('pointermove', onPointerMove, { passive: true });
    window.addEventListener('pointerdown', onDown);
    window.addEventListener('pointerup', onUp);
    document.addEventListener('mouseleave', onLeave);

    let rafId = 0;
    const tick = () => {
      ringX += (targetX - ringX) * 0.42;
      ringY += (targetY - ringY) * 0.42;
      angle += isInteractive ? 5.2 : 1.8;

      const show = visible && !isTextField;

      if (coreRef.current) {
        coreRef.current.style.opacity = show ? '1' : '0';
        coreRef.current.style.transform = `translate3d(${targetX}px, ${targetY}px, 0) translate(-50%, -50%) scale(${
          isPressed ? 0.85 : 1
        })`;
      }

      if (ringRef.current) {
        const ringScale = isPressed ? 0.82 : isInteractive ? 1.4 : 1;
        ringRef.current.style.opacity = show ? '1' : '0';
        ringRef.current.style.transform = `translate3d(${ringX}px, ${ringY}px, 0) translate(-50%, -50%) scale(${ringScale})`;
        const spinner = ringRef.current.querySelector<HTMLElement>('[data-ring-spin]');
        if (spinner) {
          spinner.style.transform = `rotate(${angle}deg)`;
        }
        const arc = ringRef.current.querySelector<SVGPathElement>('[data-bat-arc]');
        if (arc) {
          arc.style.opacity = isInteractive ? '0.95' : '0.3';
          arc.style.stroke = isInteractive ? '#3DF0FF' : '#F5F3EA';
        }
      }

      if (ctx && canvas) {
        ctx.clearRect(0, 0, canvas.width, canvas.height);
        for (let i = trail.length - 1; i >= 0; i--) {
          const p = trail[i];
          p.x += p.vx;
          p.y += p.vy;
          p.life -= 0.06;
          if (p.life <= 0) {
            trail.splice(i, 1);
            continue;
          }
          ctx.beginPath();
          ctx.arc(p.x, p.y, 1.6 * p.life, 0, Math.PI * 2);
          ctx.fillStyle = `rgba(232, 184, 74, ${p.life * 0.5})`;
          ctx.fill();
        }
      }

      rafId = window.requestAnimationFrame(tick);
    };
    rafId = window.requestAnimationFrame(tick);

    return () => {
      window.cancelAnimationFrame(rafId);
      window.removeEventListener('resize', resize);
      window.removeEventListener('pointermove', onPointerMove);
      window.removeEventListener('pointerdown', onDown);
      window.removeEventListener('pointerup', onUp);
      document.removeEventListener('mouseleave', onLeave);
    };
  }, [capable]);

  if (!capable) return null;

  return (
    <>
      <canvas
        ref={canvasRef}
        aria-hidden="true"
        className="pointer-events-none fixed inset-0 z-[90]"
      />

      {/* Instant 1:1 Cricket Ball Core + Exact Click Pinpoint (zero lag) */}
      <div
        ref={coreRef}
        aria-hidden="true"
        className="pointer-events-none fixed top-0 left-0 z-[96] opacity-0 will-change-transform"
      >
        <div className="relative flex items-center justify-center w-3.5 h-3.5 rounded-full bg-[#D92330] border border-[#F5F3EA] shadow-[0_0_0_1px_rgba(5,8,10,0.9)]">
          <span className="w-1 h-1 rounded-full bg-[#F5F3EA]" />
        </div>
      </div>

      {/* Smooth Outer Seam Reticle + Bat-Swing Arc */}
      <div
        ref={ringRef}
        aria-hidden="true"
        className="pointer-events-none fixed top-0 left-0 z-[95] opacity-0 will-change-transform transition-opacity duration-150"
      >
        <svg viewBox="0 0 40 40" className="w-9 h-9">
          <g data-ring-spin style={{ transformOrigin: '20px 20px' }}>
            <circle
              cx="20"
              cy="20"
              r="14"
              fill="none"
              stroke="#F5F3EA"
              strokeOpacity="0.55"
              strokeWidth="1.25"
              strokeDasharray="3.5 3"
            />
            <path
              data-bat-arc
              d="M6 25 A 16 16 0 0 1 25 6"
              fill="none"
              stroke="#F5F3EA"
              strokeWidth="1.75"
              strokeLinecap="round"
            />
          </g>
        </svg>
      </div>
    </>
  );
}
