import { useEffect, useState } from 'react';
import { Captions, Check, Gauge, Pause, Play, Share2 } from 'lucide-react';
import { soundEngine } from '../audio/soundEngine';
import { CricketBallIcon, StumpsIcon } from '../components/icons/CricketIcons';
import { CRICKET_REELS, type ReelClip } from '../data/showcaseData';
import { useCrickBroStore } from '../store/useCrickBroStore';

function ReelCard({ clip }: { clip: ReelClip }) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const [playing, setPlaying] = useState(true);
  const [slowMo, setSlowMo] = useState(false);
  const [progress, setProgress] = useState(25);
  const [captionsOn, setCaptionsOn] = useState(true);
  const [burstCount, setBurstCount] = useState(0);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!playing || reducedMotion) return;
    const stepMs = slowMo ? 140 : 60;
    const id = window.setInterval(() => {
      setProgress((p) => (p >= 100 ? 0 : p + 1.5));
    }, stepMs);
    return () => window.clearInterval(id);
  }, [playing, slowMo, reducedMotion]);

  const ballX = 40 + (progress / 100) * 200;
  const ballY = 230 - Math.sin((progress / 100) * Math.PI) * (clip.accentTone === 'gold' ? 140 : 60);

  const handleShare = async () => {
    void soundEngine.play('batClick');
    const url = `${window.location.origin}/reels#${clip.id}`;
    try {
      await navigator.clipboard?.writeText(url);
    } catch {
      // Clipboard may be restricted in headless contexts
    }
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
  };

  return (
    <article
      className="snap-start cb-glass-card rounded-panel max-w-md w-full mx-auto overflow-hidden flex flex-col border border-hairline"
      data-testid={`reel-card-${clip.id}`}
    >
      {/* 9:16 Cinema Stage */}
      <div className="relative aspect-[9/12] bg-gradient-to-b from-[#040709] via-[#07110D] to-[#0C1C14] p-5 flex flex-col justify-between overflow-hidden">
        {/* Top Metadata Overlay */}
        <div className="relative z-10 flex items-center justify-between gap-2 text-[11px] font-mono">
          <span className="px-2.5 py-1 rounded bg-night-pitch/80 border border-hairline text-floodlight">
            {clip.match}
          </span>
          <span className="px-2.5 py-1 rounded bg-night-pitch/80 border border-hairline text-telemetry tabular-nums">
            {clip.speedKph}
          </span>
        </div>

        {/* Animated Pitch & Ball-Flight Canvas */}
        <svg viewBox="0 0 280 280" className="w-full h-56 my-auto" aria-hidden="true">
          <ellipse cx="140" cy="245" rx="125" ry="26" fill="#0E251A" stroke="rgba(245,243,234,0.12)" />
          <line x1="25" y1="245" x2="255" y2="245" stroke="rgba(245,243,234,0.22)" strokeDasharray="4 4" />
          {/* Stumps at crease */}
          <line x1="234" y1="210" x2="234" y2="242" stroke="#E8B84A" strokeWidth="2" />
          <line x1="240" y1="210" x2="240" y2="242" stroke="#E8B84A" strokeWidth="2" />
          <line x1="246" y1="210" x2="246" y2="242" stroke="#E8B84A" strokeWidth="2" />
          {/* Trajectory Arc */}
          <path
            d={`M 40 230 Q 140 ${clip.accentTone === 'gold' ? 20 : 120} 240 230`}
            fill="none"
            stroke={clip.accentTone === 'gold' ? '#E8B84A' : clip.accentTone === 'cyan' ? '#3DF0FF' : '#D92330'}
            strokeWidth="1.75"
            strokeOpacity="0.4"
            strokeDasharray="4 3"
          />
          <circle
            cx={ballX}
            cy={ballY}
            r="7.5"
            fill={clip.accentTone === 'gold' ? '#E8B84A' : clip.accentTone === 'cyan' ? '#3DF0FF' : '#D92330'}
          />
        </svg>

        {/* Bottom Commentary + Video Captions + Custom Scrubber */}
        <div className="relative z-10 space-y-3">
          <div className="flex flex-wrap items-center gap-2">
            <span className="px-2 py-0.5 rounded bg-trophy-soft border border-trophy/35 font-mono text-[11px] text-trophy">
              {clip.distanceOrSwing}
            </span>
            {slowMo && (
              <span className="px-2 py-0.5 rounded bg-telemetry-soft border border-telemetry/35 font-mono text-[11px] text-telemetry">
                0.25x SLOW-MO
              </span>
            )}
          </div>

          <div>
            <h2 className="font-display text-3xl text-floodlight leading-none">{clip.title}</h2>
            <p className="text-xs text-floodlight-muted mt-1 leading-relaxed">{clip.commentary}</p>
          </div>

          {captionsOn && (
            <div
              className="rounded-control bg-night-pitch/85 border border-hairline px-3 py-2 text-[11px] text-floodlight leading-snug"
              data-testid={`reel-caption-${clip.id}`}
            >
              {clip.caption}
            </div>
          )}

          {/* Ball-by-Ball Scrubber with Jump Markers */}
          <div className="space-y-1.5">
            <div className="relative h-2 rounded-full bg-surface-raised border border-hairline">
              <div
                className="h-full rounded-full bg-floodlight transition-[width] duration-75"
                style={{ width: `${progress}%` }}
              />
              {clip.scrubberMarkers.map((m) => (
                <button
                  key={m.label}
                  type="button"
                  onClick={() => {
                    void soundEngine.play('leatherTap');
                    setProgress(m.pct);
                  }}
                  style={{ left: `${m.pct}%` }}
                  title={`Jump to ${m.label}`}
                  aria-label={`Jump to ${m.label}`}
                  className={`absolute top-1/2 -translate-y-1/2 -translate-x-1/2 w-3 h-3 rounded-full border border-night-pitch ${
                    m.kind === 'SIX'
                      ? 'bg-trophy'
                      : m.kind === 'WICKET'
                        ? 'bg-leather-bright'
                        : 'bg-telemetry'
                  }`}
                />
              ))}
            </div>
            <div className="flex justify-between text-[10px] font-mono text-floodlight-dim">
              {clip.scrubberMarkers.map((m) => (
                <button
                  key={m.label}
                  type="button"
                  onClick={() => setProgress(m.pct)}
                  className="hover:text-floodlight transition-colors"
                >
                  {m.label}
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* Custom Controls Bar */}
      <div className="px-4 py-3 bg-surface-card border-t border-hairline flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={() => setPlaying((p) => !p)}
            aria-label={playing ? 'Pause reel' : 'Play reel'}
            className="w-8 h-8 rounded-control bg-surface-raised border border-hairline text-floodlight inline-flex items-center justify-center hover:border-floodlight/30"
          >
            {playing ? <Pause className="w-3.5 h-3.5" strokeWidth={1.5} /> : <Play className="w-3.5 h-3.5" strokeWidth={1.5} />}
          </button>

          <button
            type="button"
            onClick={() => setSlowMo((s) => !s)}
            aria-pressed={slowMo}
            className={`inline-flex items-center gap-1 px-2.5 h-8 rounded-control border text-[11px] font-mono transition-colors ${
              slowMo
                ? 'bg-telemetry-soft border-telemetry/40 text-telemetry'
                : 'bg-surface-raised border-hairline text-floodlight-muted hover:text-floodlight'
            }`}
          >
            <Gauge className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
            <span>{slowMo ? '0.25x' : '1.0x'}</span>
          </button>

          <button
            type="button"
            onClick={() => setCaptionsOn((c) => !c)}
            aria-pressed={captionsOn}
            aria-label="Toggle captions"
            className={`w-8 h-8 rounded-control border inline-flex items-center justify-center transition-colors ${
              captionsOn
                ? 'bg-surface-raised border-floodlight/30 text-floodlight'
                : 'bg-surface-card border-hairline text-floodlight-dim'
            }`}
          >
            <Captions className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
          </button>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => {
              void soundEngine.play('batClick');
              setBurstCount((c) => c + 1);
            }}
            className="inline-flex items-center gap-1.5 px-3 h-8 rounded-control bg-surface-raised border border-hairline text-xs font-mono text-trophy hover:border-trophy/50"
          >
            <CricketBallIcon className="w-3.5 h-3.5" aria-hidden="true" />
            <span>{24 + burstCount}</span>
          </button>

          <button
            type="button"
            onClick={() => {
              void soundEngine.play('stumpRattle');
              setBurstCount((c) => c + 2);
            }}
            aria-label="React with wicket"
            className="inline-flex items-center gap-1 px-2.5 h-8 rounded-control bg-surface-raised border border-hairline text-xs font-mono text-leather-bright hover:border-leather-bright/50"
          >
            <StumpsIcon className="w-3.5 h-3.5" aria-hidden="true" />
          </button>

          <button
            type="button"
            onClick={() => void handleShare()}
            className="inline-flex items-center gap-1 px-2.5 h-8 rounded-control bg-surface-raised border border-hairline text-xs text-floodlight hover:border-floodlight/30"
          >
            {copied ? <Check className="w-3.5 h-3.5 text-turf-live" /> : <Share2 className="w-3.5 h-3.5" strokeWidth={1.5} />}
            <span>{copied ? 'Copied' : 'Clip'}</span>
          </button>
        </div>
      </div>
    </article>
  );
}

export function ReelsPage() {
  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3 border-b border-hairline pb-5">
        <div>
          <div className="font-mono text-xs text-trophy">HIGHLIGHTS · BALL-BY-BALL REELS</div>
          <h1 className="font-display text-4xl sm:text-5xl text-floodlight mt-1">
            Moments Under Floodlights
          </h1>
          <p className="text-xs sm:text-sm text-floodlight-muted">
            Snap-scroll vertical cuts with ball-marker scrubbing, 0.25x slow-mo, and live captions.
          </p>
        </div>
      </div>

      <div
        className="space-y-8 snap-y snap-mandatory"
        role="region"
        aria-label="Vertical highlight reels"
      >
        {CRICKET_REELS.map((clip) => (
          <ReelCard key={clip.id} clip={clip} />
        ))}
      </div>
    </div>
  );
}
