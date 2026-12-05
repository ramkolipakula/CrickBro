import { useEffect, useRef } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { soundEngine } from '../../audio/soundEngine';
import { CINEMATIC_EASE } from '../../motion/easings';
import { useCrickBroStore } from '../../store/useCrickBroStore';

export type DeliveryImpactType = 'DOT' | 'FOUR' | 'SIX' | 'WICKET';

export interface DeliveryImpactEvent {
  id: string;
  type: DeliveryImpactType;
  label: string;
  commentary: string;
}

export function triggerCricketHaptics(type: DeliveryImpactType): void {
  if (typeof navigator === 'undefined' || typeof navigator.vibrate !== 'function') return;
  try {
    if (type === 'SIX') navigator.vibrate([90, 40, 120]);
    else if (type === 'WICKET') navigator.vibrate([110, 50, 110]);
    else if (type === 'FOUR') navigator.vibrate([45, 25, 60]);
    else navigator.vibrate(15);
  } catch {
    // Ignore restricted vibrate contexts
  }
}

/**
 * Animated Delivery Event Overlay:
 * - DOT: quiet leather thud ripple
 * - FOUR: boundary cyan/turf screen ripple
 * - SIX: full-screen shockwave, golden sparks canvas burst, slow-motion replay pill
 * - WICKET: brief desaturation wash, crimson flash, shattering stumps graphic
 */
export function BallImpactOverlay({
  event,
  onClear,
}: {
  event: DeliveryImpactEvent | null;
  onClear: () => void;
}) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    if (!event) return;

    triggerCricketHaptics(event.type);
    if (event.type === 'SIX') {
      void soundEngine.play('batCrack');
      void soundEngine.play('crowdSwell');
    } else if (event.type === 'FOUR') {
      void soundEngine.play('batCrack');
    } else if (event.type === 'WICKET') {
      void soundEngine.play('wicketDrone');
    } else {
      void soundEngine.play('leatherTap');
    }

    const timer = window.setTimeout(onClear, event.type === 'SIX' || event.type === 'WICKET' ? 2400 : 1500);
    return () => window.clearTimeout(timer);
  }, [event, onClear]);

  // Spark particles on SIX
  useEffect(() => {
    if (!event || event.type !== 'SIX' || reducedMotion) return;
    const isTestEnv = navigator.userAgent.toLowerCase().includes('jsdom');
    if (isTestEnv) return;

    const canvas = canvasRef.current;
    const ctx = canvas?.getContext('2d');
    if (!canvas || !ctx) return;

    canvas.width = window.innerWidth;
    canvas.height = window.innerHeight;

    const cx = canvas.width / 2;
    const cy = canvas.height / 2;
    const sparks = Array.from({ length: 48 }, () => {
      const angle = Math.random() * Math.PI * 2;
      const speed = 2.5 + Math.random() * 8;
      return {
        x: cx,
        y: cy,
        vx: Math.cos(angle) * speed,
        vy: Math.sin(angle) * speed - 1.5,
        life: 1,
        color: Math.random() > 0.35 ? '#E8B84A' : '#D92330',
      };
    });

    let rafId = 0;
    const draw = () => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      let alive = false;
      for (const s of sparks) {
        s.x += s.vx;
        s.y += s.vy;
        s.vy += 0.14;
        s.life -= 0.025;
        if (s.life > 0) {
          alive = true;
          ctx.beginPath();
          ctx.arc(s.x, s.y, 2.5 * s.life, 0, Math.PI * 2);
          ctx.fillStyle = s.color;
          ctx.globalAlpha = Math.max(0, s.life);
          ctx.fill();
        }
      }
      ctx.globalAlpha = 1;
      if (alive) rafId = window.requestAnimationFrame(draw);
    };
    rafId = window.requestAnimationFrame(draw);
    return () => window.cancelAnimationFrame(rafId);
  }, [event, reducedMotion]);

  return (
    <AnimatePresence>
      {event && (
        <motion.div
          key={event.id}
          data-testid="ball-impact-overlay"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.28, ease: CINEMATIC_EASE }}
          className={`pointer-events-none fixed inset-0 z-50 flex items-center justify-center p-6 ${
            event.type === 'WICKET' ? 'backdrop-grayscale-[75%] bg-leather-soft/25' : ''
          }`}
        >
          {event.type === 'SIX' && !reducedMotion && (
            <canvas ref={canvasRef} className="fixed inset-0 w-full h-full" aria-hidden="true" />
          )}

          {/* Shockwave Ring for FOUR / SIX */}
          {(event.type === 'SIX' || event.type === 'FOUR') && !reducedMotion && (
            <motion.div
              initial={{ scale: 0.35, opacity: 0.85 }}
              animate={{ scale: 2.3, opacity: 0 }}
              transition={{ duration: 0.9, ease: CINEMATIC_EASE }}
              className={`absolute w-56 h-56 rounded-full border-2 ${
                event.type === 'SIX' ? 'border-trophy' : 'border-telemetry'
              }`}
            />
          )}

          {/* Impact Card */}
          <motion.div
            initial={reducedMotion ? { opacity: 1 } : { scale: 0.88, y: 14, opacity: 0 }}
            animate={{ scale: 1, y: 0, opacity: 1 }}
            exit={reducedMotion ? { opacity: 0 } : { scale: 0.96, opacity: 0 }}
            transition={{ duration: 0.32, ease: CINEMATIC_EASE }}
            className={`relative cb-glass-card rounded-panel px-7 py-5 max-w-md w-full text-center border ${
              event.type === 'SIX'
                ? 'border-trophy/60'
                : event.type === 'WICKET'
                  ? 'border-leather-bright/70'
                  : event.type === 'FOUR'
                    ? 'border-telemetry/55'
                    : 'border-hairline'
            }`}
          >
            {event.type === 'WICKET' && (
              <svg viewBox="0 0 64 40" className="w-16 h-10 mx-auto mb-2 text-leather-bright" aria-hidden="true">
                <line x1="22" y1="36" x2="14" y2="8" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
                <line x1="32" y1="36" x2="32" y2="10" stroke="#F5F3EA" strokeWidth="2.5" strokeLinecap="round" />
                <line x1="42" y1="36" x2="50" y2="9" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
                <line x1="12" y1="5" x2="22" y2="2" stroke="#E8B84A" strokeWidth="2" strokeLinecap="round" />
                <line x1="42" y1="3" x2="53" y2="6" stroke="#E8B84A" strokeWidth="2" strokeLinecap="round" />
              </svg>
            )}

            <div className="font-mono text-[11px] text-floodlight-muted">
              {event.type === 'SIX'
                ? 'MAXIMUM · SLOW-MOTION REPLAY'
                : event.type === 'WICKET'
                  ? 'STUMPS SHATTERED · BREAKTHROUGH'
                  : event.type === 'FOUR'
                    ? 'BOUNDARY ROPE PIERCED'
                    : 'DOT BALL · PRESSURE HOLDS'}
            </div>
            <div
              className={`font-display text-5xl tracking-wider mt-1 ${
                event.type === 'SIX'
                  ? 'text-trophy'
                  : event.type === 'WICKET'
                    ? 'text-leather-bright'
                    : event.type === 'FOUR'
                      ? 'text-telemetry'
                      : 'text-floodlight'
              }`}
            >
              {event.label}
            </div>
            <p className="text-xs text-floodlight-muted mt-1.5 leading-relaxed">{event.commentary}</p>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
