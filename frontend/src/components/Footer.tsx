import { Link } from 'react-router-dom';
import { useCrickBroStore } from '../store/useCrickBroStore';
import { StumpToggle } from './StumpToggle';

export function Footer() {
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const setLowPowerMode = useCrickBroStore((s) => s.setLowPowerMode);
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const setReducedMotion = useCrickBroStore((s) => s.setReducedMotion);
  const customCursorEnabled = useCrickBroStore((s) => s.customCursorEnabled);
  const setCustomCursorEnabled = useCrickBroStore((s) => s.setCustomCursorEnabled);
  const reducedSound = useCrickBroStore((s) => s.reducedSound);
  const setReducedSound = useCrickBroStore((s) => s.setReducedSound);

  return (
    <footer className="border-t border-hairline bg-night-pitch/90 mt-16 relative z-10">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-10 grid grid-cols-1 md:grid-cols-12 gap-8">
        <div className="md:col-span-5 space-y-3">
          <div className="flex items-baseline gap-2.5">
            <span className="font-display text-2xl tracking-wider text-floodlight">CRICKBRO</span>
            <span className="text-xs text-trophy font-medium">Feel Every Ball.</span>
          </div>
          <p className="text-xs text-floodlight-muted leading-relaxed max-w-sm">
            Under the lights, legends are made. Live provider scorecards, tactical over intelligence, and Cricsheet historical replay inside a night-stadium broadcast frame.
          </p>
          <p className="text-[11px] text-floodlight-dim leading-relaxed">
            Statistical estimates derived from observed match state are tactical projections, never guarantees.
          </p>
        </div>

        <div className="md:col-span-3 space-y-2 text-xs">
          <div className="font-medium text-floodlight">Broadcast Scenes</div>
          <ul className="space-y-1.5 text-floodlight-muted">
            <li>
              <Link to="/" className="hover:text-floodlight transition-colors">
                The Tunnel (Home)
              </Link>
            </li>
            <li>
              <Link to="/matches" className="hover:text-floodlight transition-colors">
                Live & Upcoming Fixtures
              </Link>
            </li>
            <li>
              <Link to="/intelligence" className="hover:text-floodlight transition-colors">
                The War Room (Intelligence)
              </Link>
            </li>
            <li>
              <Link to="/scenarios" className="hover:text-floodlight transition-colors">
                Historical Scenarios
              </Link>
            </li>
            <li>
              <Link to="/players/arjun-verma" className="hover:text-floodlight transition-colors">
                Player Biopic
              </Link>
            </li>
            <li>
              <Link to="/reels" className="hover:text-floodlight transition-colors">
                Highlights & Reels
              </Link>
            </li>
            <li>
              <Link to="/bro-zone" className="hover:text-floodlight transition-colors">
                Bro Zone
              </Link>
            </li>
            <li>
              <Link to="/cabinet" className="hover:text-floodlight transition-colors">
                3D Trophy Cabinet
              </Link>
            </li>
          </ul>
        </div>

        <div className="md:col-span-4 space-y-3 text-xs">
          <div className="font-medium text-floodlight">Playback & Attribution</div>
          <div className="flex flex-wrap items-center gap-2">
            <StumpToggle
              checked={lowPowerMode}
              onToggle={() => setLowPowerMode(!lowPowerMode)}
              label="Toggle low power mode"
              activeLabel="Low Power"
              inactiveLabel="Full FX"
            />
            <StumpToggle
              checked={reducedMotion}
              onToggle={() => setReducedMotion(!reducedMotion)}
              label="Toggle reduced motion"
              activeLabel="Calm Motion"
              inactiveLabel="Cinema Motion"
            />
            <StumpToggle
              checked={customCursorEnabled}
              onToggle={() => setCustomCursorEnabled(!customCursorEnabled)}
              label="Toggle cricket seam cursor"
              activeLabel="Seam Cursor"
              inactiveLabel="OS Cursor"
            />
            <StumpToggle
              checked={reducedSound}
              onToggle={() => setReducedSound(!reducedSound)}
              label="Toggle reduced sound"
              activeLabel="Soft Audio"
              inactiveLabel="Full Audio"
            />
          </div>
          <ul className="space-y-1 text-floodlight-muted">
            <li>
              <Link to="/simulation" className="hover:text-floodlight transition-colors">
                Simulation & Custom Match Engine
              </Link>
            </li>
            <li>
              <Link to="/replay" className="hover:text-floodlight transition-colors">
                Cricsheet Historical Replay
              </Link>
            </li>
            <li className="pt-1 text-floodlight-dim">
              Live feed: <span className="text-floodlight-muted">CricketData.org</span> · Archive:{' '}
              <a
                href="https://cricsheet.org/"
                target="_blank"
                rel="noreferrer"
                className="text-telemetry underline underline-offset-2 hover:text-floodlight"
              >
                Cricsheet.org
              </a>
            </li>
          </ul>
        </div>
      </div>
    </footer>
  );
}
