import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { cricketApi } from '../api/client';

export function CreateMatchPage() {
  const navigate = useNavigate();
  const [teamA, setTeamA] = useState('');
  const [teamB, setTeamB] = useState('');
  const [battingFirst, setBattingFirst] = useState<'A' | 'B'>('A');
  const [venue, setVenue] = useState('');
  const [matchDate, setMatchDate] = useState('');
  const [oversPerInnings, setOversPerInnings] = useState(20);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);

    const trimmedA = teamA.trim();
    const trimmedB = teamB.trim();
    if (!trimmedA || !trimmedB) {
      setError('Both Team A and Team B are required.');
      return;
    }
    if (trimmedA.toLowerCase() === trimmedB.toLowerCase()) {
      setError('Team A and Team B must be different.');
      return;
    }

    setSubmitting(true);
    try {
      const created = await cricketApi.createMatch({
        teamA: trimmedA,
        teamB: trimmedB,
        battingFirstTeam: battingFirst === 'A' ? trimmedA : trimmedB,
        venue: venue.trim() || undefined,
        matchDate: matchDate || undefined,
        oversPerInnings,
      });
      navigate(`/matches/${created.matchId}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create match');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="max-w-2xl mx-auto space-y-6">
      <div>
        <div className="text-xs font-semibold text-forestMid">Match Lab</div>
        <h1 className="font-editorial text-3xl text-forest mt-1">Create T20 Match</h1>
        <p className="text-sm text-inkMuted mt-1">
          Initialize a two-innings fixture ready for idempotent ball-by-ball scoring.
        </p>
      </div>

      <form
        onSubmit={(e) => void handleSubmit(e)}
        className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-5"
      >
        {error && (
          <div className="bg-cricketRedSoft/65 border border-cricketRed/35 rounded-control px-4 py-3 text-xs text-ink">
            {error}
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div>
            <label htmlFor="teamA" className="block text-xs font-medium text-inkMuted mb-1.5">
              Team A
            </label>
            <input
              id="teamA"
              type="text"
              required
              value={teamA}
              onChange={(e) => setTeamA(e.target.value)}
              placeholder="e.g. India"
              className="w-full px-3.5 py-2 rounded-control bg-paper border border-hairline text-sm text-ink focus:outline-none focus:border-forest"
            />
          </div>

          <div>
            <label htmlFor="teamB" className="block text-xs font-medium text-inkMuted mb-1.5">
              Team B
            </label>
            <input
              id="teamB"
              type="text"
              required
              value={teamB}
              onChange={(e) => setTeamB(e.target.value)}
              placeholder="e.g. Australia"
              className="w-full px-3.5 py-2 rounded-control bg-paper border border-hairline text-sm text-ink focus:outline-none focus:border-forest"
            />
          </div>
        </div>

        <div>
          <label className="block text-xs font-medium text-inkMuted mb-1.5">Batting First</label>
          <div className="grid grid-cols-2 gap-3">
            <button
              type="button"
              onClick={() => setBattingFirst('A')}
              className={`px-3.5 py-2.5 rounded-control text-sm font-medium border text-left transition-colors ${
                battingFirst === 'A'
                  ? 'bg-pitchSoft border-forest text-forest'
                  : 'bg-paper border-hairline text-inkMuted hover:border-forestMid'
              }`}
            >
              {teamA.trim() || 'Team A'}
            </button>
            <button
              type="button"
              onClick={() => setBattingFirst('B')}
              className={`px-3.5 py-2.5 rounded-control text-sm font-medium border text-left transition-colors ${
                battingFirst === 'B'
                  ? 'bg-pitchSoft border-forest text-forest'
                  : 'bg-paper border-hairline text-inkMuted hover:border-forestMid'
              }`}
            >
              {teamB.trim() || 'Team B'}
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div className="sm:col-span-2">
            <label htmlFor="venue" className="block text-xs font-medium text-inkMuted mb-1.5">
              Venue (optional)
            </label>
            <input
              id="venue"
              type="text"
              value={venue}
              onChange={(e) => setVenue(e.target.value)}
              placeholder="e.g. Wankhede Stadium"
              className="w-full px-3.5 py-2 rounded-control bg-paper border border-hairline text-sm text-ink focus:outline-none focus:border-forest"
            />
          </div>

          <div>
            <label htmlFor="overs" className="block text-xs font-medium text-inkMuted mb-1.5">
              Overs / Innings
            </label>
            <input
              id="overs"
              type="number"
              min={1}
              max={50}
              value={oversPerInnings}
              onChange={(e) => setOversPerInnings(Number(e.target.value))}
              className="w-full px-3.5 py-2 rounded-control bg-paper border border-hairline text-sm text-ink tabular-nums focus:outline-none focus:border-forest"
            />
          </div>
        </div>

        <div>
          <label htmlFor="matchDate" className="block text-xs font-medium text-inkMuted mb-1.5">
            Match Date (optional)
          </label>
          <input
            id="matchDate"
            type="date"
            value={matchDate}
            onChange={(e) => setMatchDate(e.target.value)}
            className="w-full sm:w-56 px-3.5 py-2 rounded-control bg-paper border border-hairline text-sm text-ink focus:outline-none focus:border-forest"
          />
        </div>

        <div className="pt-4 flex items-center justify-end gap-3 border-t border-hairline">
          <button
            type="button"
            onClick={() => navigate('/simulation')}
            className="px-4 py-2 rounded-control text-sm font-medium text-inkMuted hover:text-ink"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={submitting}
            className="px-5 py-2.5 rounded-control text-sm font-semibold bg-forest text-paper hover:bg-forestMid disabled:opacity-50 transition-colors"
          >
            {submitting ? 'Creating...' : 'Create Match'}
          </button>
        </div>
      </form>
    </div>
  );
}
