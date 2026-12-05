import { useCrickBroStore } from '../store/useCrickBroStore';

export type CrickBroSoundEffect =
  | 'leatherTap'
  | 'batClick'
  | 'stumpRattle'
  | 'floodlightChunk'
  | 'batCrack'
  | 'crowdSwell'
  | 'crowdMurmur'
  | 'heartbeat'
  | 'ballWhip'
  | 'wicketDrone'
  | 'trophyChime';

const FILE_MAP: Record<CrickBroSoundEffect, string> = {
  leatherTap: '/audio/ui-leather-tap.mp3',
  batClick: '/audio/ui-bat-click.mp3',
  stumpRattle: '/audio/ui-stump-toggle.mp3',
  floodlightChunk: '/audio/floodlight-chunk.mp3',
  batCrack: '/audio/bat-crack-impact.mp3',
  crowdSwell: '/audio/crowd-roar-six.mp3',
  crowdMurmur: '/audio/crowd-murmur-distant.mp3',
  heartbeat: '/audio/heartbeat-seam.mp3',
  ballWhip: '/audio/ball-whip.mp3',
  wicketDrone: '/audio/stump-shatter.mp3',
  trophyChime: '/audio/trophy-chime.mp3',
};

/**
 * Hybrid Audio Manager:
 * Uses custom MP3 stems from /public/audio/ when supplied by the user,
 * and falls back seamlessly to synthesized Web Audio API foley.
 * Tracks active playback handles so skipping a cinematic immediately halts ongoing stems.
 */
class CrickBroSoundEngine {
  private ctx: AudioContext | null = null;
  private availableFiles = new Set<string>();
  private checkedFiles = new Set<string>();
  private activeNodes: Array<{ stop: () => void }> = [];
  private activeHtmlAudios: HTMLAudioElement[] = [];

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

  public stopAll(): void {
    for (const node of this.activeNodes) {
      try {
        node.stop();
      } catch {
        // Already stopped
      }
    }
    this.activeNodes = [];

    for (const audio of this.activeHtmlAudios) {
      try {
        audio.pause();
        audio.currentTime = 0;
      } catch {
        // Ignore cleanup errors
      }
    }
    this.activeHtmlAudios = [];
  }

  public async play(effect: CrickBroSoundEffect): Promise<void> {
    const { isMuted, reducedSound } = useCrickBroStore.getState();
    if (isMuted) return;

    const gainScale = reducedSound ? 0.35 : 1;
    const path = FILE_MAP[effect];

    if (await this.hasAudioFile(path)) {
      try {
        const audio = new Audio(path);
        audio.volume = Math.min(1, 0.6 * gainScale);
        this.activeHtmlAudios.push(audio);
        audio.addEventListener('ended', () => {
          this.activeHtmlAudios = this.activeHtmlAudios.filter((a) => a !== audio);
        });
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
      case 'crowdMurmur': {
        this.noiseBand(ctx, now, 2.4, 340, 0.055 * scale, 0.7);
        break;
      }
      case 'heartbeat': {
        this.tone(ctx, now, 68, 36, 0.14, 0.24 * scale, 'sine');
        this.tone(ctx, now + 0.19, 58, 32, 0.16, 0.18 * scale, 'sine');
        break;
      }
      case 'floodlightChunk': {
        this.tone(ctx, now, 95, 32, 0.26, 0.28 * scale, 'sawtooth');
        this.noiseBurst(ctx, now, 0.14, 420, 0.19 * scale);
        break;
      }
      case 'ballWhip': {
        this.noiseBand(ctx, now, 0.45, 1100, 0.18 * scale, 0.08);
        this.tone(ctx, now, 280, 110, 0.35, 0.1 * scale, 'sine');
        break;
      }
      case 'batCrack': {
        this.noiseBurst(ctx, now, 0.06, 2600, 0.36 * scale);
        this.tone(ctx, now, 310, 72, 0.14, 0.26 * scale, 'triangle');
        break;
      }
      case 'crowdSwell': {
        this.noiseBand(ctx, now, 2.6, 820, 0.2 * scale, 0.45);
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

  private trackNode(stopFn: () => void, durationMs: number): void {
    const entry = { stop: stopFn };
    this.activeNodes.push(entry);
    window.setTimeout(() => {
      this.activeNodes = this.activeNodes.filter((n) => n !== entry);
    }, durationMs);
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
    this.trackNode(() => osc.stop(), (duration + 0.1) * 1000);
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
    this.trackNode(() => source.stop(), (duration + 0.1) * 1000);
  }

  private noiseBand(
    ctx: AudioContext,
    startTime: number,
    duration: number,
    centerHz: number,
    peakVolume: number,
    attackSec: number
  ): void {
    const sampleCount = Math.max(1, Math.floor(ctx.sampleRate * duration));
    const buffer = ctx.createBuffer(1, sampleCount, ctx.sampleRate);
    const data = buffer.getChannelData(0);
    let lastOut = 0;
    for (let i = 0; i < sampleCount; i++) {
      const white = Math.random() * 2 - 1;
      lastOut = (lastOut + 0.04 * white) / 1.04;
      data[i] = lastOut * 3.5;
    }

    const source = ctx.createBufferSource();
    source.buffer = buffer;

    const filter = ctx.createBiquadFilter();
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(centerHz, startTime);
    filter.Q.setValueAtTime(0.85, startTime);

    const gain = ctx.createGain();
    gain.gain.setValueAtTime(0.0001, startTime);
    gain.gain.linearRampToValueAtTime(Math.max(0.0001, peakVolume), startTime + attackSec);
    gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

    source.connect(filter);
    filter.connect(gain);
    gain.connect(ctx.destination);
    source.start(startTime);
    source.stop(startTime + duration + 0.05);
    this.trackNode(() => source.stop(), (duration + 0.15) * 1000);
  }
}

export const soundEngine = new CrickBroSoundEngine();
