/**
 * CrickBro — "Stadium at Night" Cinematic Design Tokens
 * Single source of truth for palette, typography, spacing (4px scale), radii, and motion curves.
 */
export const designTokens = {
  brand: {
    name: 'CrickBro',
    tagline: 'Feel Every Ball.',
  },
  colors: {
    // 60% Dominant Night Surfaces
    nightPitch: '#05080A',
    nightTurf: '#0B1410',
    surfaceCard: '#0C1215',
    surfaceRaised: '#121B1D',
    surfaceElevated: '#182426',

    // Text Ramp (Floodlight White + Tinted Neutrals)
    floodlight: '#F5F3EA',
    floodlightMuted: '#A4ADA6',
    floodlightDim: '#727D76',

    // Borders & Atmospheric Haze
    hairline: 'rgba(245, 243, 234, 0.10)',
    rimLight: 'rgba(245, 243, 234, 0.16)',
    haze: 'rgba(255, 240, 200, 0.08)',

    // 30% Turf / Secondary Anchors
    turfDark: '#0F3D2A',
    turfMid: '#1F7A4D',
    turfLive: '#38B87C',

    // 10% High-Meaning Accents
    leather: '#B3121E',
    leatherBright: '#D92330',
    trophy: '#E8B84A',
    telemetry: '#3DF0FF',

    // Transitional aliases mapped to Stadium at Night (for Phases 3-5 chart refs)
    paper: '#05080A',
    surface: '#0C1215',
    ink: '#F5F3EA',
    inkMuted: '#A4ADA6',
    forest: '#38B87C',
    pitch: '#5FD197',
    cricketRed: '#D92330',
    amberClay: '#E8B84A',
  },
  typography: {
    display: '"Bebas Neue", Impact, sans-serif',
    body: 'Inter, system-ui, -apple-system, sans-serif',
    mono: '"JetBrains Mono", ui-monospace, monospace',
    weights: {
      regular: 400,
      medium: 500,
      semibold: 600,
    },
    scale: {
      meta: '12px',
      caption: '13px',
      body: '15px',
      sectionTitle: '28px',
      heroDisplay: 'clamp(44px, 7vw, 88px)',
    },
  },
  spacing: {
    1: 4,
    2: 8,
    3: 12,
    4: 16,
    5: 20,
    6: 24,
    8: 32,
    12: 48,
    16: 64,
    20: 80,
    24: 96,
  },
  radius: {
    keycap: '4px',
    control: '8px',
    card: '12px',
    panel: '16px',
    pill: '9999px',
  },
  motion: {
    microMs: 260,
    heroMs: 850,
    epicMs: 1200,
    easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
    easingTuple: [0.22, 1, 0.36, 1] as const,
  },
  breakpoints: {
    sm: 640,
    md: 768,
    lg: 1024,
    xl: 1280,
    ultrawide: 1600,
  },
} as const;

export type DesignTokens = typeof designTokens;
