/**
 * Canonical cinematic motion curves & durations.
 * Nothing linear is used for UI choreography.
 */
export const CINEMATIC_EASE = [0.22, 1, 0.36, 1] as const;
export const CINEMATIC_EASE_CSS = 'cubic-bezier(0.22, 1, 0.36, 1)';
export const TENSION_EASE = [0.65, 0, 0.35, 1] as const;

export const MOTION_DURATION = {
  micro: 0.26,
  standard: 0.42,
  hero: 0.85,
  epic: 1.25,
} as const;
