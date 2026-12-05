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
 * Custom Cricket Ball Seam Cursor:
 * - Crimson leather ball + stitched seam follows pointer smoothly via rAF
 * - Leaves subtle seam-spin spark trail on movement
 * - Morphs into a bat-swing arc over interactive targets (links, buttons, [data-cursor="action"])
 * - Automatically disables on touch/coarse pointers, reduced-motion, or low-power mode.
 */
export function CustomCursor() {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const [enabled, setEnabled] = useState(false);

  const cursorRef = useRef<HTMLDivElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const isTestEnv = navigator.userAgent.toLowerCase().includes('jsdom');
    const finePointer = window.matchMedia('(hover: hover) and (pointer: fine)').matches;
    const shouldEnable = !isTestEnv && finePointer && !reducedMotion && !lowPowerMode;
    setEnabled(shouldEnable);

    if (shouldEnable) {
      document.body.classList.add('cb-custom-cursor-active');
    } else {
      document.body.classList.remove('cb-custom-cursor-active');
    }

    return () => {
      document.body.classList.remove('cb-custom-cursor-active');
    };
  }, [reducedMotion, lowPowerMode]);

  useEffect(() => {
    if (!enabled) return;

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
    let currentX = -100;
    let currentY = -100;
    let angle = 0;
    let isInteractive = false;
    let isPressed = false;
    let visible = false;
    const trail: TrailDot[] = [];

    const onMove = (e: MouseEvent) => {
      visible = true;
      const dx = e.clientX - targetX;
      const dy = e.clientY - targetY;
      targetX = e.clientX;
      targetY = e.clientY;

      const speed = Math.hypot(dx, dy);
      if (speed > 4 && trail.length < 28) {
        trail.push({
          x: targetX,
          y: targetY,
          vx: -dx * 0.08 + (Math.random() - 0.5) * 0.6,
          vy: -dy * 0.08 + (Math.random() - 0.5) * 0.6,
          life: 1,
        });
      }

      const targetEl = e.target as HTMLElement | null;
      isInteractive = Boolean(
        targetEl?.closest('a, button, [role="button"], input, select, textarea, [data-cursor="action"]')
      );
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

    window.addEventListener('mousemove', onMove, { passive: true });
    window.addEventListener('mousedown', onDown);
    window.addEventListener('mouseup', onUp);
    document.addEventListener('mouseleave', onLeave);

    let rafId = 0;
    const tick = () => {
      currentX += (targetX - currentX) * 0.28;
      currentY += (targetY - currentY) * 0.28;
      angle += isInteractive ? 5.5 : 2.2;

      const cursorEl = cursorRef.current;
      if (cursorEl) {
        const scale = isPressed ? 0.85 : isInteractive ? 1.55 : 1;
        cursorEl.style.opacity = visible ? '1' : '0';
        cursorEl.style.transform = `translate3d(${currentX}px, ${currentY}px, 0) translate(-50%, -50%) scale(${scale})`;
        cursorEl.dataset.interactive = isInteractive ? 'true' : 'false';
      }

      if (ctx && canvas) {
        ctx.clearRect(0, 0, canvas.width, canvas.height);
        for (let i = trail.length - 1; i >= 0; i--) {
          const p = trail[i];
          p.x += p.vx;
          p.y += p.vy;
          p.life -= 0.055;
          if (p.life <= 0) {
            trail.splice(i, 1);
            continue;
          }
          ctx.beginPath();
          ctx.arc(p.x, p.y, 1.5 * p.life, 0, Math.PI * 2);
          ctx.fillStyle = `rgba(232, 184, 74, ${p.life * 0.55})`;
          ctx.fill();
        }
      }

      if (cursorEl) {
        const seam = cursorEl.querySelector<HTMLElement>('[data-seam]');
        if (seam) {
          seam.style.transform = `rotate(${angle}deg)`;
        }
      }

      rafId = window.requestAnimationFrame(tick);
    };
    rafId = window.requestAnimationFrame(tick);

    return () => {
      window.cancelAnimationFrame(rafId);
      window.removeEventListener('resize', resize);
      window.removeEventListener('mousemove', onMove);
      window.removeEventListener('mousedown', onDown);
      window.removeEventListener('mouseup', onUp);
      document.removeEventListener('mouseleave', onLeave);
    };
  }, [enabled]);

  if (!enabled) return null;

  return (
    <>
      <canvas
        ref={canvasRef}
        aria-hidden="true"
        className="pointer-events-none fixed inset-0 z-[90]"
      />
      <div
        ref={cursorRef}
        aria-hidden="true"
        data-interactive="false"
        className="pointer-events-none fixed top-0 left-0 z-[95] opacity-0 transition-opacity duration-200 group"
      >
        {/* Bat-swing outer arc on interactive hover */}
        <svg
          viewBox="0 0 36 36"
          className="w-8 h-8 -m-2 transition-transform duration-200 ease-cinematic"
        >
          <path
            d="M7 25 A 14 14 0 0 1 25 7"
            fill="none"
            stroke="#F5F3EA"
            strokeWidth="1.25"
            strokeLinecap="round"
            className="opacity-40"
          />
          <g data-seam>
            <circle cx="18" cy="18" r="6" fill="#B3121E" stroke="#F5F3EA" strokeOpacity="0.45" strokeWidth="1" />
            <path
              d="M15 13.5 Q18 18 15 22.5 M21 13.5 Q18 18 21 22.5"
              fill="none"
              stroke="#F5F3EA"
              strokeWidth="1"
              strokeDasharray="1.6 1.2"
            />
          </g>
        </svg>
      </div>
    </>
  );
}
