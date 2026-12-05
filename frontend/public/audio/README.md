# CrickBro Audio Asset Drop-In Guide

CrickBro's `soundEngine` (`src/audio/soundEngine.ts`) currently synthesizes Web Audio API foley as zero-dependency placeholders.
Whenever you are ready to replace them with recorded/mastered stems, drop MP3 (or WebM/OGG) files into `frontend/public/audio/` using the **exact filenames** below. CrickBro will automatically detect and play them in place of the synthesizer.

| Filename | Where It Plays | Recommended Length | Loop | Target Loudness |
|---|---|---|---|---|
| `stadium-bed-night.mp3` | Ambient stadium night bed across screens (Phase 2+) | 30–60s seamless | Yes | -28 LUFS (subtle bed) |
| `crowd-murmur-distant.mp3` | Opening Scene beat 1 (tunnel hush) | 6–10s | No | -24 LUFS |
| `floodlight-chunk.mp3` | Opening Scene beat 4 (4 floodlight tower banks igniting) | 0.6–1.0s | No | -12 LUFS |
| `heartbeat-seam.mp3` | Opening Scene beat 3 + Pressure Mode last 5 overs | 1.2s pulse | Yes | -16 LUFS |
| `ball-whip.mp3` | Opening Scene beat 5 (delivery whip down pitch) | 0.8s | No | -14 LUFS |
| `bat-crack-impact.mp3` | Opening Scene beat 6 + live SIX / FOUR impact | 0.5–0.8s | No | -8 LUFS (punchy transient) |
| `crowd-roar-six.mp3` | Opening Scene beat 7 + Match Day Cockpit six shockwave | 3.5–5.0s | No | -12 LUFS |
| `stump-shatter.mp3` | Wicket fall + DRS review stinger | 1.2–1.8s | No | -10 LUFS |
| `ui-leather-tap.mp3` | Navigation link & card tap | 0.1–0.2s | No | -20 LUFS |
| `ui-bat-click.mp3` | Primary CTA / button click | 0.1–0.2s | No | -18 LUFS |
| `ui-stump-toggle.mp3` | Stump toggle switch | 0.15–0.25s | No | -18 LUFS |
| `trophy-chime.mp3` | Milestone 50/100 + Trophy Cabinet badge unlock | 1.2–2.0s | No | -14 LUFS |
