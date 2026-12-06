import { useState } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { MessageSquare, Send, Sparkles, Vote } from 'lucide-react';
import { soundEngine } from '../audio/soundEngine';
import { CricketBallIcon, FloodlightTowerIcon, StumpsIcon } from '../components/icons/CricketIcons';
import { CINEMATIC_EASE } from '../motion/easings';
import { useCrickBroStore } from '../store/useCrickBroStore';

interface FanCallMessage {
  id: string;
  handle: string;
  message: string;
  tag: string;
}

const INITIAL_FEED: FanCallMessage[] = [
  { id: 'f1', handle: 'WankhedeNorth', message: 'Verma on 99* — whole upper tier standing right now.', tag: '99* WATCH' },
  { id: 'f2', handle: 'YorkerWatcher', message: 'Starc going wide of the crease, watch the slower bumper.', tag: 'TACTICAL' },
  { id: 'f3', handle: 'PavilionEnd', message: '24 off 14 balls. One clean swing changes everything.', tag: 'CHASE' },
];

const SHOT_CALLS = [
  { id: 'SIX', label: 'Deep Square Six', outcome: 'Cleared the fence by 12 meters! +120 Bro Pts' },
  { id: 'FOUR', label: 'Extra Cover Four', outcome: 'Raced across wet turf for 4! +60 Bro Pts' },
  { id: 'DOT', label: 'Yorker Dot Ball', outcome: 'Jammed onto the bootlace — zero runs. +40 Bro Pts' },
  { id: 'WICKET', label: 'Off-Stump Strike', outcome: 'Bail lit crimson — breakthrough! +150 Bro Pts' },
] as const;

export function BroZonePage() {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const [messages, setMessages] = useState<FanCallMessage[]>(INITIAL_FEED);
  const [draft, setDraft] = useState('');
  const [waveTicks, setWaveTicks] = useState<Array<{ id: number; kind: 'SIX' | 'STUMP' | 'LIGHTS' }>>([]);
  const [waveCounts, setWaveCounts] = useState({ six: 142, stump: 68, lights: 94 });

  const [selectedCall, setSelectedCall] = useState<(typeof SHOT_CALLS)[number]['id']>('SIX');
  const [swingLocked, setSwingLocked] = useState(false);
  const [revealText, setRevealText] = useState<string | null>(null);

  const [pollChoice, setPollChoice] = useState<string | null>(null);
  const [pollVotes, setPollVotes] = useState({ hazlewood: 54, cummins: 31, starc: 15 });

  const triggerWave = (kind: 'SIX' | 'STUMP' | 'LIGHTS') => {
    void soundEngine.play(kind === 'SIX' ? 'batCrack' : kind === 'STUMP' ? 'stumpRattle' : 'floodlightChunk');
    setWaveCounts((c) => ({
      six: kind === 'SIX' ? c.six + 1 : c.six,
      stump: kind === 'STUMP' ? c.stump + 1 : c.stump,
      lights: kind === 'LIGHTS' ? c.lights + 1 : c.lights,
    }));
    const id = Date.now() + Math.random();
    setWaveTicks((prev) => [...prev.slice(-10), { id, kind }]);
    window.setTimeout(() => {
      setWaveTicks((prev) => prev.filter((item) => item.id !== id));
    }, 1200);
  };

  const lockShotSwing = () => {
    void soundEngine.play('batCrack');
    setSwingLocked(true);
    setRevealText(null);
    window.setTimeout(() => {
      const match = SHOT_CALLS.find((s) => s.id === selectedCall) ?? SHOT_CALLS[0];
      setRevealText(match.outcome);
      setSwingLocked(false);
    }, reducedMotion ? 80 : 620);
  };

  const handleSend = (e: React.FormEvent) => {
    e.preventDefault();
    const clean = draft.trim();
    if (!clean) return;
    void soundEngine.play('leatherTap');
    setMessages((prev) => [
      { id: `u-${Date.now()}`, handle: 'You (Stadium Pass)', message: clean, tag: 'LIVE CALL' },
      ...prev,
    ]);
    setDraft('');
  };

  const totalVotes = pollVotes.hazlewood + pollVotes.cummins + pollVotes.starc;

  return (
    <div className="space-y-8">
      <div className="border-b border-hairline pb-5 space-y-1.5">
        <div className="font-mono text-xs text-telemetry">COMMUNITY · BRO ZONE</div>
        <h1 className="font-display text-4xl sm:text-5xl text-floodlight">
          Fifty Thousand Voices Under Lights
        </h1>
        <p className="text-sm text-floodlight-muted max-w-2xl">
          Call the next delivery with a bat swing, ride the stadium reaction wave, and vote on captaincy calls in real time.
        </p>
      </div>

      {/* Live Reaction Wave Strip */}
      <section className="cb-glass-card rounded-panel p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-display text-2xl text-floodlight">Crowd Wave Telemetry</h2>
            <p className="text-xs text-floodlight-muted">
              Tap a stadium signal to send a pulse across the stands.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => triggerWave('SIX')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-control bg-trophy-soft border border-trophy/40 text-xs font-mono text-trophy hover:border-trophy"
            >
              <CricketBallIcon className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Six Roar ({waveCounts.six})</span>
            </button>
            <button
              type="button"
              onClick={() => triggerWave('STUMP')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-control bg-leather-soft border border-leather-bright/45 text-xs font-mono text-leather-bright hover:border-leather-bright"
            >
              <StumpsIcon className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Wicket Wave ({waveCounts.stump})</span>
            </button>
            <button
              type="button"
              onClick={() => triggerWave('LIGHTS')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-control bg-telemetry-soft border border-telemetry/40 text-xs font-mono text-telemetry hover:border-telemetry"
            >
              <FloodlightTowerIcon className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Lights Up ({waveCounts.lights})</span>
            </button>
          </div>
        </div>

        {/* Animated Wave Horizon */}
        <div className="relative h-14 rounded-card bg-night-pitch/80 border border-hairline overflow-hidden flex items-center px-4">
          <span className="text-[11px] font-mono text-floodlight-dim">STADIUM WAVE STREAM</span>
          <AnimatePresence>
            {waveTicks.map((t, idx) => (
              <motion.span
                key={t.id}
                initial={reducedMotion ? { opacity: 1 } : { x: 0, y: 8, opacity: 0, scale: 0.7 }}
                animate={{ x: 180 + idx * 14, y: -4, opacity: 1, scale: 1 }}
                exit={{ opacity: 0 }}
                transition={{ duration: 0.9, ease: CINEMATIC_EASE }}
                className={`absolute left-28 inline-flex items-center justify-center w-7 h-7 rounded-full border ${
                  t.kind === 'SIX'
                    ? 'bg-trophy-soft border-trophy text-trophy'
                    : t.kind === 'STUMP'
                      ? 'bg-leather-soft border-leather-bright text-leather-bright'
                      : 'bg-telemetry-soft border-telemetry text-telemetry'
                }`}
              >
                {t.kind === 'SIX' ? (
                  <CricketBallIcon className="w-3.5 h-3.5" />
                ) : t.kind === 'STUMP' ? (
                  <StumpsIcon className="w-3.5 h-3.5" />
                ) : (
                  <FloodlightTowerIcon className="w-3.5 h-3.5" />
                )}
              </motion.span>
            ))}
          </AnimatePresence>
        </div>
      </section>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Call Your Shot — Bat Swing Prediction */}
        <section className="lg:col-span-6 cb-glass-card rounded-panel p-6 space-y-5">
          <div className="flex items-center justify-between">
            <div>
              <div className="font-mono text-[11px] text-trophy">PREDICTION · NEXT BALL (17.5)</div>
              <h2 className="font-display text-3xl text-floodlight mt-0.5">Call Your Shot</h2>
            </div>
            <Sparkles className="w-5 h-5 text-trophy" strokeWidth={1.5} aria-hidden="true" />
          </div>

          <div className="grid grid-cols-2 gap-2.5">
            {SHOT_CALLS.map((shot) => (
              <button
                key={shot.id}
                type="button"
                onClick={() => {
                  void soundEngine.play('leatherTap');
                  setSelectedCall(shot.id);
                }}
                className={`px-3.5 py-2.5 rounded-card border text-left text-xs font-medium transition-colors ${
                  selectedCall === shot.id
                    ? 'bg-surface-elevated border-trophy text-floodlight'
                    : 'bg-night-pitch/70 border-hairline text-floodlight-muted hover:text-floodlight'
                }`}
              >
                {shot.label}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-4">
            <button
              type="button"
              onClick={lockShotSwing}
              disabled={swingLocked}
              className="flex-1 inline-flex items-center justify-center gap-2 px-5 py-3 rounded-control bg-floodlight text-night-pitch text-sm font-semibold hover:bg-white transition-colors disabled:opacity-60"
            >
              <span>{swingLocked ? 'Swinging through the line...' : 'Swing Bat to Lock Call'}</span>
            </button>
          </div>

          {/* Bat Swing Arc Visualization & Reveal */}
          <div className="rounded-card bg-night-pitch/75 border border-hairline p-4 flex items-center justify-between gap-4">
            <svg viewBox="0 0 80 48" className="w-20 h-12 shrink-0" aria-hidden="true">
              <path
                d="M12 40 Q 40 6 68 38"
                fill="none"
                stroke="#3DF0FF"
                strokeWidth="1.5"
                strokeDasharray="3 3"
                opacity={swingLocked || revealText ? 0.9 : 0.35}
              />
              <motion.line
                x1="40"
                y1="42"
                x2="40"
                y2="14"
                stroke="#E8B84A"
                strokeWidth="4"
                strokeLinecap="round"
                animate={
                  swingLocked && !reducedMotion
                    ? { rotate: [-42, 46] }
                    : { rotate: revealText ? 36 : -28 }
                }
                transition={{ duration: 0.45, ease: CINEMATIC_EASE }}
                style={{ transformOrigin: '40px 42px' }}
              />
            </svg>
            <div className="flex-1 text-xs">
              {revealText ? (
                <div className="font-mono text-trophy font-semibold" data-testid="shot-call-reveal">
                  {revealText}
                </div>
              ) : (
                <div className="text-floodlight-muted">
                  Pick your outcome above and swing the bat to lock your prediction for Ball 17.5.
                </div>
              )}
            </div>
          </div>
        </section>

        {/* Live Poll & Fan Chat */}
        <section className="lg:col-span-6 space-y-6">
          {/* Captaincy Poll */}
          <div className="cb-glass-card rounded-panel p-6 space-y-4">
            <div className="flex items-center gap-2">
              <Vote className="w-4 h-4 text-telemetry" strokeWidth={1.5} aria-hidden="true" />
              <h2 className="font-display text-2xl text-floodlight">Who Bowls Over 19?</h2>
            </div>
            <div className="space-y-2.5">
              {(
                [
                  { key: 'hazlewood', label: 'Josh Hazlewood', votes: pollVotes.hazlewood },
                  { key: 'cummins', label: 'Pat Cummins', votes: pollVotes.cummins },
                  { key: 'starc', label: 'Mitchell Starc (Finish Spell)', votes: pollVotes.starc },
                ] as const
              ).map((opt) => {
                const pct = Math.round((opt.votes / totalVotes) * 100);
                const selected = pollChoice === opt.key;
                return (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => {
                      if (pollChoice === opt.key) return;
                      void soundEngine.play('leatherTap');
                      setPollChoice(opt.key);
                      setPollVotes((v) => ({ ...v, [opt.key]: v[opt.key] + 1 }));
                    }}
                    className={`w-full text-left rounded-card border p-3 transition-colors ${
                      selected
                        ? 'border-telemetry bg-telemetry-soft/50'
                        : 'border-hairline bg-night-pitch/65 hover:border-floodlight/25'
                    }`}
                  >
                    <div className="flex justify-between text-xs font-medium text-floodlight mb-1.5">
                      <span>{opt.label}</span>
                      <span className="font-mono tabular-nums text-telemetry">{pct}%</span>
                    </div>
                    <div className="h-1.5 rounded-full bg-surface-raised overflow-hidden">
                      <div className="h-full bg-telemetry rounded-full" style={{ width: `${pct}%` }} />
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Match Thread */}
          <div className="cb-glass-card rounded-panel p-6 space-y-4">
            <div className="flex items-center gap-2">
              <MessageSquare className="w-4 h-4 text-trophy" strokeWidth={1.5} aria-hidden="true" />
              <h2 className="font-display text-2xl text-floodlight">Dugout Chatter</h2>
            </div>

            <form onSubmit={handleSend} className="flex gap-2">
              <input
                type="text"
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder="Drop your tactical call for the final 14 balls"
                className="flex-1 px-3.5 py-2 rounded-control bg-night-pitch border border-hairline text-xs text-floodlight placeholder:text-floodlight-dim"
              />
              <button
                type="submit"
                aria-label="Post message"
                className="px-4 py-2 rounded-control bg-floodlight text-night-pitch text-xs font-semibold inline-flex items-center gap-1.5 hover:bg-white"
              >
                <Send className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
                <span>Send</span>
              </button>
            </form>

            <div className="space-y-2 max-h-56 overflow-y-auto">
              {messages.map((m) => (
                <div key={m.id} className="rounded-card bg-night-pitch/70 border border-hairline px-3.5 py-2.5 text-xs">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold text-floodlight">{m.handle}</span>
                    <span className="font-mono text-[10px] text-trophy">{m.tag}</span>
                  </div>
                  <p className="text-floodlight-muted mt-1">{m.message}</p>
                </div>
              ))}
            </div>
          </div>
        </section>
      </div>
    </div>
  );
}
