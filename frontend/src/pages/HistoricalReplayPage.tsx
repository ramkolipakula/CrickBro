import { useCallback, useEffect, useState, type ChangeEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { FastForward, Pause, Play, RotateCcw, StepForward, Trophy, Upload } from 'lucide-react';
import { cricketApi } from '../api/client';
import { DeliveryBadge } from '../components/DeliveryBadge';
import { EmptyState, LoadingSkeleton } from '../components/StateFeedback';
import type { MatchSummaryResponse, ReplayStatusResponse } from '../types/cricket';

const SPEED_OPTIONS = [
  { label: '4x (100ms)', value: 100 },
  { label: '2x (250ms)', value: 250 },
  { label: '1x (500ms)', value: 500 },
  { label: '0.5x (1000ms)', value: 1000 },
];

export function HistoricalReplayPage() {
  const { matchId: routeMatchId } = useParams<{ matchId?: string }>();
  const navigate = useNavigate();

  const [replayMatches, setReplayMatches] = useState<MatchSummaryResponse[]>([]);
  const [selectedMatchId, setSelectedMatchId] = useState<string>(routeMatchId ?? '');
  const [replayStatus, setReplayStatus] = useState<ReplayStatusResponse | null>(null);
  const [speedMs, setSpeedMs] = useState<number>(250);
  const [jsonInput, setJsonInput] = useState('');
  const [sourceName, setSourceName] = useState('');
  const [loading, setLoading] = useState(false);
  const [importing, setImporting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadReplayMatches = useCallback(async () => {
    try {
      const all = await cricketApi.listMatches();
      const replays = all.filter((m) => m.source === 'CRICSHEET_REPLAY');
      setReplayMatches(replays);
      if (!routeMatchId && replays.length > 0) {
        setSelectedMatchId((prev) => prev || replays[0].matchId);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load replay matches');
    }
  }, [routeMatchId]);

  const fetchStatus = useCallback(async (id: string) => {
    if (!id) return;
    setError(null);
    try {
      const status = await cricketApi.getReplayStatus(id);
      setReplayStatus(status);
      setSpeedMs(status.speedMs);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to fetch replay status');
    }
  }, []);

  useEffect(() => {
    void loadReplayMatches();
  }, [loadReplayMatches]);

  useEffect(() => {
    if (routeMatchId) {
      setSelectedMatchId(routeMatchId);
    }
  }, [routeMatchId]);

  useEffect(() => {
    if (!selectedMatchId) return;
    setLoading(true);
    void fetchStatus(selectedMatchId).finally(() => setLoading(false));
  }, [selectedMatchId, fetchStatus]);

  useEffect(() => {
    if (!selectedMatchId || replayStatus?.status !== 'RUNNING') {
      return;
    }
    const timer = window.setInterval(() => {
      void fetchStatus(selectedMatchId);
    }, Math.max(120, Math.min(speedMs, 400)));
    return () => window.clearInterval(timer);
  }, [selectedMatchId, replayStatus?.status, speedMs, fetchStatus]);

  const handleFileUpload = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setImporting(true);
    setError(null);
    try {
      const created = await cricketApi.importCricsheetFile(file);
      setReplayStatus(created);
      setSelectedMatchId(created.matchId);
      await loadReplayMatches();
      navigate(`/replay/${created.matchId}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to import Cricsheet file');
    } finally {
      e.target.value = '';
      setImporting(false);
    }
  };

  const handleJsonImport = async () => {
    if (!jsonInput.trim()) {
      setError('Paste Cricsheet JSON content before importing.');
      return;
    }
    setImporting(true);
    setError(null);
    try {
      const created = await cricketApi.importCricsheetJson(
        sourceName.trim() || 'pasted-cricsheet.json',
        jsonInput
      );
      setReplayStatus(created);
      setSelectedMatchId(created.matchId);
      setJsonInput('');
      await loadReplayMatches();
      navigate(`/replay/${created.matchId}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to import Cricsheet JSON');
    } finally {
      setImporting(false);
    }
  };

  const handleControl = async (
    payload: Parameters<typeof cricketApi.controlReplay>[1]
  ) => {
    if (!selectedMatchId) return;
    setError(null);
    try {
      const updated = await cricketApi.controlReplay(selectedMatchId, payload);
      setReplayStatus(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Replay control command failed');
    }
  };

  const score = replayStatus?.score;

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-4 border-b border-hairline pb-6">
        <div>
          <div className="text-xs font-semibold text-forestMid">Archive Playback</div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest mt-1">
            Historical Match Replay
          </h1>
          <p className="text-sm text-inkMuted mt-1">
            Import a Cricsheet T20 JSON file and replay deliveries sequentially through the MatchEngine.
          </p>
        </div>
        {selectedMatchId && (
          <Link
            to={`/replay/${selectedMatchId}/results`}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-control text-xs font-semibold bg-surface border border-hairline text-ink hover:border-forestMid"
          >
            <Trophy className="h-4 w-4 text-amberClay" aria-hidden="true" />
            <span>View Replay Results</span>
          </Link>
        )}
      </div>

      {error && (
        <div className="bg-cricketRedSoft/65 border border-cricketRed/35 rounded-panel px-4 py-3 text-xs text-ink">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Left Column */}
        <div className="space-y-4">
          <div className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial space-y-3">
            <label
              htmlFor="replay-match-select"
              className="block text-xs font-semibold text-inkMuted"
            >
              Select Replay Match
            </label>
            <select
              id="replay-match-select"
              value={selectedMatchId}
              onChange={(e) => {
                const nextId = e.target.value;
                setSelectedMatchId(nextId);
                if (nextId) navigate(`/replay/${nextId}`);
              }}
              className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink"
            >
              <option value="">-- Choose a replay session --</option>
              {replayMatches.map((m) => (
                <option key={m.matchId} value={m.matchId}>
                  {m.teamA} vs {m.teamB} ({m.status})
                </option>
              ))}
            </select>
          </div>

          <div className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial space-y-3">
            <div className="text-xs font-semibold text-inkMuted">Import Cricsheet JSON</div>

            <label className="flex items-center justify-center gap-2 px-3 py-3 rounded-control border border-dashed border-forestMid/40 bg-paper text-xs font-semibold text-forest hover:bg-pitchSoft/50 cursor-pointer transition-colors">
              <Upload className="h-4 w-4 text-forestMid" aria-hidden="true" />
              <span>{importing ? 'Importing...' : 'Upload Cricsheet .json file'}</span>
              <input
                type="file"
                accept=".json,application/json"
                disabled={importing}
                onChange={(e) => void handleFileUpload(e)}
                className="hidden"
              />
            </label>

            <div className="text-[11px] text-inkMuted text-center">or paste Cricsheet JSON</div>

            <input
              type="text"
              value={sourceName}
              onChange={(e) => setSourceName(e.target.value)}
              placeholder="Source label (e.g. t20_wc_final.json)"
              className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink"
            />
            <textarea
              rows={5}
              value={jsonInput}
              onChange={(e) => setJsonInput(e.target.value)}
              placeholder='{"info":{"match_type":"T20",...},"innings":[...]}'
              className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs font-mono text-ink"
            />
            <button
              type="button"
              disabled={importing}
              onClick={() => void handleJsonImport()}
              className="w-full px-3 py-2.5 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid disabled:opacity-50 transition-colors"
            >
              {importing ? 'Importing...' : 'Import JSON Payload'}
            </button>
          </div>
        </div>

        {/* Right Column */}
        <div className="lg:col-span-2 space-y-4">
          {loading ? (
            <LoadingSkeleton rows={2} message="Loading replay session..." />
          ) : !replayStatus || !score ? (
            <EmptyState
              title="No replay session selected"
              description="Upload a Cricsheet T20 JSON file on the left or pick an existing replay match from the selector."
            />
          ) : (
            <>
              <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <div className="text-xs text-inkMuted">
                      {replayStatus.sourceName ?? 'Cricsheet Match'}
                    </div>
                    <h2 className="font-editorial text-2xl text-forest">
                      {score.teamA} vs {score.teamB}
                    </h2>
                  </div>
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold px-2.5 py-1 rounded-full bg-paper border border-hairline text-ink">
                      {replayStatus.status}
                    </span>
                    <span
                      className="text-xs font-semibold tabular-nums text-forest"
                      data-testid="replay-position"
                    >
                      {replayStatus.currentPosition} / {replayStatus.totalEvents} balls
                    </span>
                  </div>
                </div>

                <div className="w-full h-2.5 rounded-full bg-paper overflow-hidden border border-hairline">
                  <div
                    className="h-full bg-forest transition-[width] duration-150"
                    style={{ width: `${replayStatus.progressPercent}%` }}
                  />
                </div>

                <div className="flex flex-wrap items-center gap-2 pt-1">
                  {replayStatus.status === 'RUNNING' ? (
                    <button
                      type="button"
                      onClick={() => void handleControl({ action: 'PAUSE' })}
                      className="inline-flex items-center gap-1.5 px-4 py-2 rounded-control text-xs font-semibold bg-amberClay text-paper hover:opacity-90"
                    >
                      <Pause className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Pause</span>
                    </button>
                  ) : (
                    <button
                      type="button"
                      disabled={replayStatus.status === 'COMPLETED'}
                      onClick={() =>
                        void handleControl({ mode: 'FAST', action: 'START', speedMs })
                      }
                      className="inline-flex items-center gap-1.5 px-4 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid disabled:opacity-40"
                    >
                      <Play className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Play</span>
                    </button>
                  )}

                  <button
                    type="button"
                    disabled={replayStatus.status === 'COMPLETED'}
                    onClick={() =>
                      void handleControl({ mode: 'STEP', action: 'STEP', steps: 1 })
                    }
                    className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid disabled:opacity-40"
                  >
                    <StepForward className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Step Forward</span>
                  </button>

                  <button
                    type="button"
                    disabled={replayStatus.status === 'COMPLETED'}
                    onClick={() => void handleControl({ mode: 'FULL', action: 'START' })}
                    className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid disabled:opacity-40"
                  >
                    <FastForward className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Full Replay</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => void handleControl({ action: 'RESET', speedMs })}
                    className="inline-flex items-center gap-1.5 px-3 py-2 rounded-control text-xs font-medium bg-paper border border-hairline text-inkMuted hover:text-ink"
                  >
                    <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Reset</span>
                  </button>

                  <div className="ml-auto flex items-center gap-2">
                    <label htmlFor="replay-speed" className="text-xs text-inkMuted">
                      Speed
                    </label>
                    <select
                      id="replay-speed"
                      value={speedMs}
                      onChange={(e) => setSpeedMs(Number(e.target.value))}
                      className="px-2.5 py-1.5 rounded-control bg-paper border border-hairline text-xs text-ink"
                    >
                      {SPEED_OPTIONS.map((opt) => (
                        <option key={opt.value} value={opt.value}>
                          {opt.label}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
              </div>

              <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4">
                <div className="flex flex-wrap items-baseline justify-between gap-4">
                  <div>
                    <div className="text-xs font-semibold text-forestMid">
                      Innings {score.currentInningsNumber} · {score.battingTeam}
                    </div>
                    <div className="flex items-baseline gap-3 mt-1 tabular-nums">
                      <span
                        className="font-editorial text-4xl text-forest"
                        data-testid="replay-score"
                      >
                        {score.runs}/{score.wickets}
                      </span>
                      <span className="text-base text-ink">{score.overs} ov</span>
                    </div>
                  </div>
                  {score.target !== null && (
                    <div className="text-right tabular-nums">
                      <div className="text-xs text-inkMuted">Target</div>
                      <div className="text-xl font-bold text-amberClay">{score.target}</div>
                    </div>
                  )}
                </div>

                {score.resultSummary && (
                  <div className="bg-pitchSoft border border-forest/20 rounded-control px-4 py-2.5 text-sm font-semibold text-forest">
                    {score.resultSummary}
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs pt-2 border-t border-hairline">
                  <div>
                    <span className="text-inkMuted">Striker: </span>
                    <span className="font-semibold text-ink">{score.striker ?? '—'}</span>
                  </div>
                  <div>
                    <span className="text-inkMuted">Non-Striker: </span>
                    <span className="font-semibold text-ink">{score.nonStriker ?? '—'}</span>
                  </div>
                  <div>
                    <span className="text-inkMuted">Bowler: </span>
                    <span className="font-semibold text-ink">{score.currentBowler ?? '—'}</span>
                  </div>
                </div>

                {score.recentDeliveries.length > 0 && (
                  <div>
                    <div className="text-xs text-inkMuted mb-2">Recent Deliveries</div>
                    <div className="flex flex-wrap gap-2">
                      {score.recentDeliveries.map((del) => (
                        <DeliveryBadge key={del.eventId} event={del} />
                      ))}
                    </div>
                  </div>
                )}
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
}
