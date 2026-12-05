import { Link } from 'react-router-dom';

export function Footer() {
  return (
    <footer className="border-t border-hairline bg-surface/70 mt-16">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-10 grid grid-cols-1 md:grid-cols-12 gap-8">
        <div className="md:col-span-5 space-y-2.5">
          <div className="font-editorial text-xl text-forest">CrickBro</div>
          <p className="text-xs text-inkMuted leading-relaxed max-w-sm">
            An editorial cricket intelligence publication combining live provider scorecards, tactical over analysis, and Cricsheet historical match comparisons.
          </p>
          <p className="text-[11px] text-inkMuted leading-relaxed">
            Disclaimer: Win probabilities, bowling allocation predictions, and key-over projections are statistical estimates derived from observed match state and are not guarantees.
          </p>
        </div>

        <div className="md:col-span-3 space-y-2 text-xs">
          <div className="font-semibold text-ink">Explore</div>
          <ul className="space-y-1.5 text-inkMuted">
            <li>
              <Link to="/" className="hover:text-forest transition-colors">
                Home
              </Link>
            </li>
            <li>
              <Link to="/matches" className="hover:text-forest transition-colors">
                Live & Upcoming Matches
              </Link>
            </li>
            <li>
              <Link to="/intelligence" className="hover:text-forest transition-colors">
                CrickBro Intelligence
              </Link>
            </li>
            <li>
              <Link to="/scenarios" className="hover:text-forest transition-colors">
                Historical Matches
              </Link>
            </li>
          </ul>
        </div>

        <div className="md:col-span-4 space-y-2 text-xs">
          <div className="font-semibold text-ink">Match Lab & Attribution</div>
          <ul className="space-y-1.5 text-inkMuted">
            <li>
              <Link to="/simulation" className="hover:text-forest transition-colors">
                Simulation & Custom Match Engine
              </Link>
            </li>
            <li>
              <Link to="/replay" className="hover:text-forest transition-colors">
                Cricsheet Historical Replay
              </Link>
            </li>
            <li className="pt-1">
              Live data integration: <span className="text-ink font-medium">CricketData.org</span> (server-side cached).
            </li>
            <li>
              Historical archive format:{' '}
              <a
                href="https://cricsheet.org/"
                target="_blank"
                rel="noreferrer"
                className="text-forest underline underline-offset-2 hover:text-forestMid"
              >
                Cricsheet.org
              </a>
              .
            </li>
          </ul>
        </div>
      </div>
    </footer>
  );
}
