/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        paper: '#F7F5EE',
        surface: '#FFFFFF',
        pitchSoft: '#EAF0E5',
        oat: '#EFECE3',
        forest: '#123F32',
        forestMid: '#2F6B50',
        pitch: '#7D9B63',
        cricketRed: '#B64035',
        cricketRedSoft: '#F9EAE8',
        ink: '#18251F',
        inkMuted: '#58625A',
        hairline: '#E3E4DA',
        amberClay: '#9A6B2F',
        amberClaySoft: '#FBF3E4',
      },
      fontFamily: {
        serif: ['"DM Serif Display"', 'Georgia', 'Cambria', '"Times New Roman"', 'serif'],
        sans: ['Inter', 'system-ui', '-apple-system', 'BlinkMacSystemFont', '"Segoe UI"', 'sans-serif'],
        mono: ['"JetBrains Mono"', 'ui-monospace', 'SFMono-Regular', 'Menlo', 'monospace'],
      },
      boxShadow: {
        editorial: '0 1px 2px rgba(24, 37, 31, 0.04), 0 8px 24px -12px rgba(18, 63, 50, 0.08)',
        cardHover: '0 2px 6px rgba(24, 37, 31, 0.05), 0 14px 32px -12px rgba(18, 63, 50, 0.14)',
        glass: '0 4px 20px -6px rgba(24, 37, 31, 0.08)',
      },
      borderRadius: {
        card: '14px',
        panel: '18px',
        control: '10px',
      },
    },
  },
  plugins: [],
};
