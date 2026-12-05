import { create } from 'zustand';
import { createJSONStorage, persist } from 'zustand/middleware';

export type FeedSourceMode = 'AUTO' | 'SIMULATED';

export interface CrickBroState {
  // Audio
  isMuted: boolean;
  audioUnlocked: boolean;
  reducedSound: boolean;
  setMuted: (muted: boolean) => void;
  toggleMute: () => void;
  unlockAudio: () => void;
  setReducedSound: (reduced: boolean) => void;

  // Data feed mode: AUTO uses Spring Boot backend and falls back automatically if unreachable
  feedMode: FeedSourceMode;
  backendOnline: boolean;
  fallbackActive: boolean;
  lastBackendCheckAt: string | null;
  setFeedMode: (mode: FeedSourceMode) => void;
  toggleSimulatedFeed: () => void;
  reportBackendStatus: (online: boolean) => void;

  // Motion & Performance
  reducedMotion: boolean;
  lowPowerMode: boolean;
  customCursorEnabled: boolean;
  setReducedMotion: (reduced: boolean) => void;
  setLowPowerMode: (lowPower: boolean) => void;
  setCustomCursorEnabled: (enabled: boolean) => void;

  // Cinematic Opening
  introSeen: boolean;
  replayRequested: boolean;
  markIntroSeen: () => void;
  requestIntroReplay: () => void;
  clearIntroReplay: () => void;
}

function getSystemReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return false;
  }
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

export const useCrickBroStore = create<CrickBroState>()(
  persist(
    (set, get) => ({
      isMuted: true,
      audioUnlocked: false,
      reducedSound: false,
      setMuted: (isMuted) => set({ isMuted }),
      toggleMute: () => set((s) => ({ isMuted: !s.isMuted, audioUnlocked: true })),
      unlockAudio: () => set({ audioUnlocked: true }),
      setReducedSound: (reducedSound) => set({ reducedSound }),

      feedMode: 'AUTO',
      backendOnline: true,
      fallbackActive: false,
      lastBackendCheckAt: null,
      setFeedMode: (feedMode) =>
        set((s) => ({
          feedMode,
          fallbackActive: feedMode === 'SIMULATED' ? true : !s.backendOnline,
        })),
      toggleSimulatedFeed: () => {
        const nextMode: FeedSourceMode = get().feedMode === 'SIMULATED' ? 'AUTO' : 'SIMULATED';
        set((s) => ({
          feedMode: nextMode,
          fallbackActive: nextMode === 'SIMULATED' ? true : !s.backendOnline,
        }));
      },
      reportBackendStatus: (online) =>
        set((s) => ({
          backendOnline: online,
          fallbackActive: s.feedMode === 'SIMULATED' || !online,
          lastBackendCheckAt: new Date().toISOString(),
        })),

      reducedMotion: getSystemReducedMotion(),
      lowPowerMode: false,
      customCursorEnabled: true,
      setReducedMotion: (reducedMotion) => set({ reducedMotion }),
      setLowPowerMode: (lowPowerMode) => set({ lowPowerMode }),
      setCustomCursorEnabled: (customCursorEnabled) => set({ customCursorEnabled }),

      introSeen: false,
      replayRequested: false,
      markIntroSeen: () => set({ introSeen: true, replayRequested: false }),
      requestIntroReplay: () => set({ replayRequested: true }),
      clearIntroReplay: () => set({ replayRequested: false }),
    }),
    {
      name: 'crickbro_preferences_v1',
      storage: createJSONStorage(() => {
        if (typeof window !== 'undefined' && window.localStorage) {
          return window.localStorage;
        }
        return {
          getItem: () => null,
          setItem: () => {},
          removeItem: () => {},
        };
      }),
      partialize: (state) => ({
        isMuted: state.isMuted,
        reducedSound: state.reducedSound,
        feedMode: state.feedMode,
        lowPowerMode: state.lowPowerMode,
        customCursorEnabled: state.customCursorEnabled,
        introSeen: state.introSeen,
      }),
    }
  )
);

/**
 * Convenience selector: returns true whenever simulated data is actively powering the UI.
 */
export const selectIsSimulatedFeed = (s: CrickBroState): boolean =>
  s.feedMode === 'SIMULATED' || s.fallbackActive || !s.backendOnline;
