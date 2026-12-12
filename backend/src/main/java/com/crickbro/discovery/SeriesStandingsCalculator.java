package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchOutcomeType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Pure deterministic series standings and ICC-compliant Net Run Rate (NRR) calculator.
 *
 * <p>Never fabricates tournament points, NRR, revised DLS quotas, or qualification rules when
 * competition rules or underlying ball-by-ball/DLS metadata are insufficient.
 */
public final class SeriesStandingsCalculator {

    private static final Pattern DLS_OR_METHOD_PATTERN =
            Pattern.compile("(?i)(?:\\bD/L\\b|\\bDLS\\b|\\bVJD\\b|DUCKWORTH)");

    private SeriesStandingsCalculator() {
    }

    public static StandingsCalculationResult calculate(
            MatchFormat primaryFormat,
            List<SeriesMatchInput> matches
    ) {
        if (matches == null || matches.isEmpty()) {
            return new StandingsCalculationResult(
                    List.of(),
                    "INSUFFICIENT_DATA",
                    "No canonical public matches recorded for this series.",
                    "NO_RULES",
                    "No series matches available to derive standings.",
                    false,
                    false,
                    null
            );
        }

        Set<MatchFormat> distinctFormats = new LinkedHashSet<>();
        for (SeriesMatchInput m : matches) {
            if (m.format() != null) {
                distinctFormats.add(m.format());
            }
        }
        boolean isMixedFormat = distinctFormats.size() > 1;
        boolean isAllTest = !isMixedFormat
                && (primaryFormat == MatchFormat.TEST || distinctFormats.equals(Set.of(MatchFormat.TEST)));
        boolean isUniformLimitedOvers = !isMixedFormat
                && !isAllTest
                && !distinctFormats.isEmpty()
                && distinctFormats.stream().allMatch(f -> f == MatchFormat.T20 || f == MatchFormat.ODI);

        Map<String, TeamAcc> teams = new LinkedHashMap<>();
        int completedCount = 0;
        int nrrEligibleMatches = 0;
        int nrrSkippedDlsOrRevised = 0;
        int nrrSkippedIncomplete = 0;

        for (SeriesMatchInput m : matches) {
            TeamAcc a = teams.computeIfAbsent(normalizeKey(m.teamA()), k -> new TeamAcc(m.teamA().trim()));
            TeamAcc b = teams.computeIfAbsent(normalizeKey(m.teamB()), k -> new TeamAcc(m.teamB().trim()));

            if (m.outcomeType() == MatchOutcomeType.IN_PROGRESS) {
                continue;
            }
            completedCount++;
            a.played++;
            b.played++;

            switch (m.outcomeType()) {
                case WIN -> {
                    String winNorm = m.winnerTeam() != null ? normalizeKey(m.winnerTeam()) : "";
                    if (winNorm.equals(normalizeKey(m.teamA()))) {
                        a.won++;
                        b.lost++;
                        a.addForm("W");
                        b.addForm("L");
                    } else if (winNorm.equals(normalizeKey(m.teamB()))) {
                        b.won++;
                        a.lost++;
                        b.addForm("W");
                        a.addForm("L");
                    } else {
                        a.noResult++;
                        b.noResult++;
                        a.addForm("N");
                        b.addForm("N");
                    }
                }
                case TIE -> {
                    a.tied++;
                    b.tied++;
                    a.addForm("T");
                    b.addForm("T");
                }
                case DRAW -> {
                    a.drawn++;
                    b.drawn++;
                    a.addForm("D");
                    b.addForm("D");
                }
                case NO_RESULT, IN_PROGRESS -> {
                    a.noResult++;
                    b.noResult++;
                    a.addForm("N");
                    b.addForm("N");
                }
            }

            // ICC Net Run Rate applies only to uniform limited-overs matches with complete non-DLS regulation innings
            boolean limitedOvers = isUniformLimitedOvers
                    && m.format() != MatchFormat.TEST
                    && m.oversPerInnings() != null
                    && m.oversPerInnings() > 0;
            if (limitedOvers && m.outcomeType() != MatchOutcomeType.NO_RESULT) {
                if (m.innings().size() == 2) {
                    SeriesInningsInput inn1 = m.innings().get(0);
                    SeriesInningsInput inn2 = m.innings().get(1);
                    boolean revisedTargetDetected = inn2.targetRuns() != null && inn2.targetRuns() != (inn1.runs() + 1);
                    if (m.dlsOrRevisedTarget() || revisedTargetDetected) {
                        // Revised DLS overs/par scores are not stored in V1-V9; never assume match-level overs_per_innings
                        nrrSkippedDlsOrRevised++;
                    } else if (inn1.hasBallData() && inn2.hasBallData()
                            && !normalizeKey(inn1.battingTeam()).equals(normalizeKey(inn2.battingTeam()))) {
                        int ballsQuota = m.oversPerInnings() * 6;
                        if (inn1.legalBalls() > ballsQuota || inn2.legalBalls() > ballsQuota) {
                            nrrSkippedIncomplete++;
                        } else {
                            int effBalls1 = effectiveNrrBalls(inn1, ballsQuota);
                            int effBalls2 = effectiveNrrBalls(inn2, ballsQuota);
                            if (effBalls1 > 0 && effBalls2 > 0) {
                                TeamAcc bat1 = teams.get(normalizeKey(inn1.battingTeam()));
                                TeamAcc bat2 = teams.get(normalizeKey(inn2.battingTeam()));
                                if (bat1 != null && bat2 != null) {
                                    bat1.runsFor += inn1.runs();
                                    bat1.ballsFacedNrr += effBalls1;
                                    bat1.runsAgainst += inn2.runs();
                                    bat1.ballsBowledNrr += effBalls2;

                                    bat2.runsFor += inn2.runs();
                                    bat2.ballsFacedNrr += effBalls2;
                                    bat2.runsAgainst += inn1.runs();
                                    bat2.ballsBowledNrr += effBalls1;
                                    nrrEligibleMatches++;
                                } else {
                                    nrrSkippedIncomplete++;
                                }
                            } else {
                                nrrSkippedIncomplete++;
                            }
                        }
                    } else {
                        nrrSkippedIncomplete++;
                    }
                } else {
                    nrrSkippedIncomplete++;
                }
            }
        }

        int teamsCount = teams.size();
        boolean isMultiTeamTournament = isUniformLimitedOvers && teamsCount >= 3;
        boolean disableNrr = isMixedFormat || isAllTest || !isUniformLimitedOvers;

        final String pointsRuleBasis;
        final String pointsSystemNote;
        final boolean pointsAvailable;

        if (isMixedFormat) {
            String formatList = distinctFormats.stream().map(MatchFormat::name).collect(Collectors.joining(", "));
            pointsRuleBasis = "MIXED_FORMAT_NO_POINTS";
            pointsSystemNote = "Mixed-format competition (" + formatList + ") — displaying verified overall W/L/D/T/NR record without fabricated cross-format points or NRR.";
            pointsAvailable = false;
        } else if (isAllTest) {
            pointsRuleBasis = "TEST_SERIES_NO_POINTS";
            pointsSystemNote = "Test championship/custom points rules are not stored in Cricsheet archive; showing verified W/L/D/T/NR record without fabricated points or NRR.";
            pointsAvailable = false;
        } else if (!isUniformLimitedOvers) {
            pointsRuleBasis = "NO_COMPETITION_RULES";
            pointsSystemNote = "Competition format lacks verified points/NRR rules; showing verified W/L/D/T/NR record only.";
            pointsAvailable = false;
        } else if (isMultiTeamTournament) {
            pointsRuleBasis = "STANDARD_LIMITED_OVERS_2_1_0";
            pointsSystemNote = "Derived using standard 2 pts/win, 1 pt/tie or NR, 0 pts/loss (custom competition bonus/deduction rules are not stored in archive).";
            pointsAvailable = true;
        } else {
            pointsRuleBasis = "BILATERAL_HEAD_TO_HEAD";
            pointsSystemNote = "Bilateral series (" + teamsCount + " teams) — displaying verified W/L/T/NR and ICC NRR without fabricated tournament points or qualification rules.";
            pointsAvailable = false;
        }

        List<TeamAcc> sorted = new ArrayList<>(teams.values());
        sorted.sort(
                Comparator.<TeamAcc>comparingInt(t -> pointsAvailable ? t.standardPoints() : 0).reversed()
                        .thenComparing(Comparator.comparingInt((TeamAcc t) -> t.won).reversed())
                        .thenComparing(Comparator.comparing(
                                (TeamAcc t) -> disableNrr ? null : t.netRunRate(),
                                Comparator.nullsLast(Comparator.reverseOrder())))
                        .thenComparing(t -> t.teamName, String.CASE_INSENSITIVE_ORDER)
        );

        List<TeamStandingRow> rows = new ArrayList<>(sorted.size());
        boolean anyNrrComputed = false;
        for (int i = 0; i < sorted.size(); i++) {
            TeamAcc t = sorted.get(i);
            Double nrr = disableNrr ? null : t.netRunRate();
            if (nrr != null) {
                anyNrrComputed = true;
            }
            Integer pts = pointsAvailable ? t.standardPoints() : null;
            String nrrFormatted = nrr != null ? formatNrr(nrr) : "N/A";
            rows.add(new TeamStandingRow(
                    i + 1,
                    t.teamName,
                    abbreviate(t.teamName),
                    t.played,
                    t.won,
                    t.lost,
                    t.tied,
                    t.drawn,
                    t.noResult,
                    pts,
                    nrr,
                    nrrFormatted,
                    disableNrr ? 0 : t.runsFor,
                    disableNrr ? "0.0" : formatBallsAsOvers(t.ballsFacedNrr),
                    disableNrr ? 0 : t.runsAgainst,
                    disableNrr ? "0.0" : formatBallsAsOvers(t.ballsBowledNrr),
                    List.copyOf(t.recentForm)
            ));
        }

        String seriesHeadline = buildSeriesHeadline(sorted, completedCount, matches.size(), isMultiTeamTournament);
        String status;
        String statusMessage;
        if (completedCount == 0) {
            status = "INSUFFICIENT_DATA";
            statusMessage = "Matches exist for this series, but none have completed results yet.";
        } else if (isMixedFormat) {
            status = "SERIES_RECORD_ONLY";
            statusMessage = seriesHeadline + " · Cross-format points and NRR are not applicable.";
        } else if (isAllTest || !isUniformLimitedOvers) {
            status = "SERIES_RECORD_ONLY";
            statusMessage = seriesHeadline + " · Test NRR and championship points are not applicable/stored.";
        } else if (!anyNrrComputed && nrrSkippedDlsOrRevised > 0) {
            status = "PARTIAL_DATA";
            statusMessage = seriesHeadline + " · NRR unavailable: revised DLS overs/par scores are not stored in the archive.";
        } else if (!anyNrrComputed) {
            status = "PARTIAL_DATA";
            statusMessage = seriesHeadline + " · NRR unavailable due to missing regulation ball-by-ball or quota data.";
        } else if (nrrSkippedDlsOrRevised > 0 || nrrSkippedIncomplete > 0) {
            status = "PARTIAL_NRR";
            statusMessage = seriesHeadline + " · NRR computed across " + nrrEligibleMatches + " match(es) ("
                    + nrrSkippedDlsOrRevised + " DLS/revised-target, " + nrrSkippedIncomplete + " incomplete excluded).";
        } else {
            status = "READY";
            statusMessage = seriesHeadline;
        }

        return new StandingsCalculationResult(
                List.copyOf(rows),
                status,
                statusMessage,
                pointsRuleBasis,
                pointsSystemNote,
                pointsAvailable,
                anyNrrComputed,
                seriesHeadline
        );
    }

    public static boolean isDlsOrRevisedMethod(String resultSummary) {
        return resultSummary != null && DLS_OR_METHOD_PATTERN.matcher(resultSummary).find();
    }

    private static int effectiveNrrBalls(SeriesInningsInput inn, int fullQuotaBalls) {
        if (inn.allOut() && fullQuotaBalls > 0) {
            return Math.max(inn.legalBalls(), fullQuotaBalls);
        }
        return inn.legalBalls();
    }

    private static String buildSeriesHeadline(
            List<TeamAcc> sorted,
            int completedCount,
            int totalMatches,
            boolean isTournament
    ) {
        if (sorted.isEmpty() || completedCount == 0) {
            return totalMatches + " scheduled/archived match(es)";
        }
        if (isTournament) {
            TeamAcc leader = sorted.get(0);
            return leader.teamName + " top table (" + leader.won + "W, " + leader.standardPoints() + " pts) · "
                    + completedCount + " of " + totalMatches + " completed";
        }
        if (sorted.size() == 2) {
            TeamAcc first = sorted.get(0);
            TeamAcc second = sorted.get(1);
            if (first.won > second.won) {
                return first.teamName + " lead " + first.won + "–" + second.won
                        + (first.drawn > 0 ? " (" + first.drawn + " drawn)" : "");
            }
            if (first.won == second.won) {
                return "Series level " + first.won + "–" + second.won
                        + (first.drawn > 0 ? " (" + first.drawn + " drawn)" : "");
            }
        }
        return completedCount + " completed of " + totalMatches + " archived match(es)";
    }

    private static String formatNrr(double nrr) {
        return String.format(Locale.ROOT, "%+.3f", nrr);
    }

    private static String formatBallsAsOvers(int balls) {
        int safe = Math.max(0, balls);
        return (safe / 6) + "." + (safe % 6);
    }

    private static String normalizeKey(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String abbreviate(String name) {
        if (name == null || name.isBlank()) return "TM";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return name.trim().substring(0, Math.min(3, name.trim().length())).toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty() && sb.length() < 4) sb.append(Character.toUpperCase(p.charAt(0)));
        }
        return sb.toString();
    }

    private static final class TeamAcc {
        final String teamName;
        int played;
        int won;
        int lost;
        int tied;
        int drawn;
        int noResult;
        int runsFor;
        int ballsFacedNrr;
        int runsAgainst;
        int ballsBowledNrr;
        final List<String> recentForm = new ArrayList<>();

        TeamAcc(String teamName) {
            this.teamName = teamName;
        }

        int standardPoints() {
            return (won * 2) + tied + noResult;
        }

        void addForm(String token) {
            if (recentForm.size() >= 5) {
                recentForm.remove(0);
            }
            recentForm.add(token);
        }

        Double netRunRate() {
            if (ballsFacedNrr <= 0 || ballsBowledNrr <= 0) {
                return null;
            }
            double forRate = (runsFor * 6.0) / ballsFacedNrr;
            double againstRate = (runsAgainst * 6.0) / ballsBowledNrr;
            return Math.round((forRate - againstRate) * 1000.0) / 1000.0;
        }
    }

    public record SeriesInningsInput(
            int inningsNumber,
            String battingTeam,
            int runs,
            int wickets,
            int legalBalls,
            boolean declared,
            boolean hasBallData,
            Integer targetRuns
    ) {
        public SeriesInningsInput(
                int inningsNumber,
                String battingTeam,
                int runs,
                int wickets,
                int legalBalls,
                boolean declared,
                boolean hasBallData
        ) {
            this(inningsNumber, battingTeam, runs, wickets, legalBalls, declared, hasBallData, null);
        }

        public boolean allOut() {
            return wickets >= 10 && !declared;
        }
    }

    public record SeriesMatchInput(
            UUID matchId,
            String teamA,
            String teamB,
            MatchFormat format,
            Integer oversPerInnings,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            List<SeriesInningsInput> innings,
            boolean dlsOrRevisedTarget
    ) {
        public SeriesMatchInput(
                UUID matchId,
                String teamA,
                String teamB,
                MatchFormat format,
                Integer oversPerInnings,
                MatchOutcomeType outcomeType,
                String winnerTeam,
                List<SeriesInningsInput> innings
        ) {
            this(matchId, teamA, teamB, format, oversPerInnings, outcomeType, winnerTeam, innings, false);
        }
    }

    public record TeamStandingRow(
            int position,
            String teamName,
            String shortName,
            int played,
            int won,
            int lost,
            int tied,
            int drawn,
            int noResult,
            Integer points,
            Double netRunRate,
            String netRunRateFormatted,
            int runsFor,
            String oversFor,
            int runsAgainst,
            String oversAgainst,
            List<String> recentForm
    ) {
    }

    public record StandingsCalculationResult(
            List<TeamStandingRow> standings,
            String status,
            String statusMessage,
            String pointsRuleBasis,
            String pointsSystemNote,
            boolean pointsAvailable,
            boolean nrrAvailable,
            String seriesHeadline
    ) {
    }
}
