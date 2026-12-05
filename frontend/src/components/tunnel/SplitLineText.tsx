import { motion } from 'framer-motion';
import { CINEMATIC_EASE, MOTION_DURATION } from '../../motion/easings';
import { useCrickBroStore } from '../../store/useCrickBroStore';

interface SplitLineTextProps {
  lines: string[];
  className?: string;
  as?: 'h1' | 'h2' | 'p';
  delayOffset?: number;
}

/**
 * Line-by-line masked reveal inspired by GSAP SplitText.
 * Renders immediately in static position when reducedMotion is enabled.
 */
export function SplitLineText({
  lines,
  className = '',
  as = 'h1',
  delayOffset = 0,
}: SplitLineTextProps) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const Tag = as;

  return (
    <Tag className={className}>
      {lines.map((line, idx) => (
        <span key={idx} className="block overflow-hidden">
          {reducedMotion ? (
            <span className="block">{line}</span>
          ) : (
            <motion.span
              className="block"
              initial={{ y: '105%', opacity: 0 }}
              animate={{ y: '0%', opacity: 1 }}
              transition={{
                duration: MOTION_DURATION.hero,
                delay: delayOffset + idx * 0.11,
                ease: CINEMATIC_EASE,
              }}
            >
              {line}
            </motion.span>
          )}
        </span>
      ))}
    </Tag>
  );
}
