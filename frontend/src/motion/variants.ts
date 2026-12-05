import { CINEMATIC_EASE, MOTION_DURATION } from './easings';

/**
 * Reusable scene transition and entrance presets.
 * Consumed by Framer Motion in Phases 2+ and CSS fallbacks in Phase 1.
 */
export const sceneCameraPan = {
  initial: { opacity: 0, x: 18 },
  animate: {
    opacity: 1,
    x: 0,
    transition: { duration: MOTION_DURATION.standard, ease: CINEMATIC_EASE },
  },
  exit: {
    opacity: 0,
    x: -14,
    transition: { duration: MOTION_DURATION.micro, ease: CINEMATIC_EASE },
  },
};

export const floodlightRise = {
  initial: { opacity: 0, y: 16 },
  animate: {
    opacity: 1,
    y: 0,
    transition: { duration: MOTION_DURATION.hero, ease: CINEMATIC_EASE },
  },
};

export function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return false;
  }
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}
