import { useCrickBroStore } from '../store/useCrickBroStore';

export type CrickBroSoundEffect =
  | 'leatherTap'
  | 'batClick'
  | 'stumpRattle'
  | 'floodlightChunk'
  | 'batCrack'
  | 'crowdSwell'
  | 'wicketDrone'
  | 'trophyChime';

const FILE_MAP: Record<CrickBroSoundEffect, string> = {
  leatherTap: '/audio/ui-leather-tap.mp3',
  batClick: '/audio/ui-bat-click.mp3',
  stumpRattle: '/audio/ui-stump-toggle.mp3',
  floodlightChunk: '/audio/floodlight-chunk.mp3',
  batCrack: '/audio/bat-crack-impact.mp3',
  crowdSwell: '/audio/crowd-roar-six.mp3',
  wicketDrone: '/audio/stump-shatter.mp3',
  trophyChime: '/audio/trophy-chime.mp3',
};

/**
 * Hybrid Audio Manager:
 * Uses custom MP3 assets from /public/audio/ when dropped in,
 * and falls back seamlessly to crisp synthesized Web Audio API foley so every interaction has weight today.
 */
class CrickBroSoundEngine {
  private ctx: AudioContext | null = null;
  private availableFiles = new Set<string>();
  private checkedFiles = new Set<string>();

  private ensureContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    const AudioCtx =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return null;
    if (!this.ctx) {
      this.ctx = new AudioCtx();
    }
    if (this.ctx.state === 'suspended') {
      void this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  public unlock(): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    useCrickBroStore.getState().unlockAudio();
  }

  public async play(effect: CrickBroSoundEffect): Promise<void> {
    const { isMuted, reducedSound } = useCrickBroStore.getState();
    if (isMuted) return;

    const gainScale = reducedSound ? 0.35 : 1;
    const path = FILE_MAP[effect];

    // Try real audio file if present in /public/audio/
    if (await this.hasAudioFile(path)) {
      try {
        const audio = new Audio(path);
        audio.volume = Math.min(1, 0.55 * gainScale);
        await audio.play();
        return;
      } catch {
        // Fall through to synthesized Web Audio foley
      }
    }

    this.synthesize(effect, gainScale);
  }

  private async hasAudioFile(path: string): Promise<boolean> {
    if (this.availableFiles.has(path)) return true;
    if (this.checkedFiles.has(path) || typeof fetch !== 'function') return false;
    this.checkedFiles.add(path);
    try {
      const res = await fetch(path, { method: 'HEAD' });
      const contentType = res.headers.get('content-type') ?? '';
      if (res.ok && contentType.startsWith('audio/')) {
        this.availableFiles.add(path);
        return true;
      }
    } catch {
      // No external file supplied yet — synthesize cleanly
    }
    return false;
  }

  private synthesize(effect: CrickBroSoundEffect, scale: number): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;

    switch (effect) {
      case 'leatherTap': {
        this.tone(ctx, now, 130, 58, 0.065, 0.14 * scale, 'triangle');
        break;
      }
      case 'batClick': {
        this.tone(ctx, now, 420, 140, 0.05, 0.16 * scale, 'sine');
        this.noiseBurst(ctx, now, 0.03, 1800, 0.12 * scale);
        break;
      }
      case 'stumpRattle': {
        this.tone(ctx, now, 680, 420, 0.045, 0.1 * scale, 'triangle');
        this.tone(ctx, now + 0.04, 520, 310, 0.055, 0.08 * scale, 'triangle');
        break;
      }
      case 'floodlightChunk': {
        this.tone(ctx, now, 90, 34, 0.24, 0.28 * scale, 'sawtooth');
        this.noiseBurst(ctx, now, 0.14, 420, 0.18 * scale);
        break;
      }
      case 'batCrack': {
        this.noiseBurst(ctx, now, 0.06, 2400, 0.32 * scale);
        this.tone(ctx, now, 260, 75, 0.12, 0.24 * scale, 'triangle');
        break;
      }
      case 'crowdSwell': {
        this.noiseBurst(ctx, now, 0.85, 780, 0.15 * scale);
        break;
      }
      case 'wicketDrone': {
        this.tone(ctx, now, 110, 52, 0.45, 0.22 * scale, 'sine');
        this.tone(ctx, now + 0.03, 740, 290, 0.09, 0.14 * scale, 'triangle');
        break;
      }
      case 'trophyChime': {
        this.tone(ctx, now, 587.33, 587.33, 0.28, 0.12 * scale, 'sine');
        this.tone(ctx, now + 0.09, 880, 880, 0.36, 0.1 * scale, 'sine');
        break;
      }
    }
  }

  private tone(
    ctx: AudioContext,
    startTime: number,
    startFreq: number,
    endFreq: number,
    duration: number,
    volume: number,
    type: OscillatorType
  ): void {
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(startFreq, startTime);
    osc.frequency.exponentialRampToValueAtTime(Math.max(20, endFreq), startTime + duration);

    gain.gain.setValueAtTime(0.0001, startTime);
    gain.gain.exponentialRampToValueAtTime(Math.max(0.0001, volume), startTime + 0.008);
    gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(startTime);
    osc.stop(startTime + duration + 0.02);
  }

  private noiseBurst(
    ctx: AudioContext,
    startTime: number,
    duration: number,
    cutoffHz: number,
    volume: number
  ): void {
    const sampleCount = Math.max(1, Math.floor(ctx.sampleRate * duration));
    const buffer = ctx.createBuffer(1, sampleCount, ctx.sampleRate);
    const data = buffer.getChannelData(0);
    for (let i = 0; i < sampleCount; i++) {
      data[i] = (Math.random() * 2 - 1) * (1 - i / sampleCount);
    }

    const source = ctx.createBufferSource();
    source.buffer = buffer;

    const filter = ctx.createBiquadFilter();
    filter.type = 'lowpass';
    filter.frequency.setValueAtTime(cutoffHz, startTime);

    const gain = ctx.createGain();
    gain.gain.setValueAtTime(Math.max(0.0001, volume), startTime);
    gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

    source.connect(filter);
    filter.connect(gain);
    gain.connect(ctx.destination);
    source.start(startTime);
    source.stop(startTime + duration + 0.02);
  }
}

export const soundEngine = new CrickBroSoundEngine();
