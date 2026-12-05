/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        // Stadium at Night — Core Cinematic Tokens
        'night-pitch': '#05080A',
        'night-turf': '#0B1410',
        'surface-card': '#0C1215',
        'surface-raised': '#121B1D',
        'surface-elevated': '#182426',
        floodlight: '#F5F3EA',
        'floodlight-muted': '#A4ADA6',
        'floodlight-dim': '#727D76',
        leather: '#B3121E',
        'leather-bright': '#D92330',
        'leather-soft': '#2B0D12',
        turf: '#0F3D2A',
        'turf-mid': '#1F7A4D',
        'turf-live': '#38B87C',
        trophy: '#E8B84A',
        'trophy-soft': '#261E0D',
        telemetry: '#3DF0FF',
        'telemetry-soft': '#0A2529',
        haze: 'rgba(255, 240, 200, 0.08)',

        // Transitional semantic aliases (keeps Phases 3-5 pages high-contrast dark until refactored)
        paper: '#05080A',
        surface: '#0C1215',
        pitchSoft: '#102A20',
        oat: '#121B1D',
        forest: '#38B87C',
        forestMid: '#2D9B64',
        pitch: '#5FD197',
        cricketRed: '#D92330',
        cricketRedSoft: '#2B0D12',
        ink: '#F5F3EA',
        inkMuted: '#A4ADA6',
        hairline: 'rgba(245, 243, 234, 0.10)',
        amberClay: '#E8B84A',
        amberClaySoft: '#261E0D',
      },
      fontFamily: {
        display: ['"Bebas Neue"', 'Impact', 'sans-serif'],
        editorial: ['"Bebas Neue"', 'Impact', 'sans-serif'],
        sans: ['Inter', 'system-ui', '-apple-system', 'BlinkMacSystemFont', '"Segoe UI"', 'sans-serif'],
        mono: ['"JetBrains Mono"', 'ui-monospace', 'SFMono-Regular', 'Menlo', 'monospace'],
      },
      boxShadow: {
        editorial: 'inset 0 1px 0 rgba(245, 243, 234, 0.12), 0 8px 28px -12px rgba(0, 0, 0, 0.72)',
        cardHover: 'inset 0 1px 0 rgba(245, 243, 234, 0.20), 0 16px 40px -12px rgba(0, 0, 0, 0.85)',
        glass: 'inset 0 1px 0 rgba(245, 243, 234, 0.14), 0 10px 30px -10px rgba(0, 0, 0, 0.75)',
        rim: 'inset 0 1px 0 rgba(245, 243, 234, 0.16)',
      },
      borderRadius: {
        control: '8px',
        card: '12px',
        panel: '16px',
      },
      transitionTimingFunction: {
        cinematic: 'cubic-bezier(0.22, 1, 0.36, 1)',
      },
    },
  },
  plugins: [],
};
