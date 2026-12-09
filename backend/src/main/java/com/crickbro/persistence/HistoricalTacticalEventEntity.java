package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "historical_tactical_events")
public class HistoricalTacticalEventEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "format", nullable = false, length = 16)
    private String format;

    @Column(name = "competition", length = 200)
    private String competition;

    @Column(name = "season", length = 32)
    private String season;

    @Column(name = "match_date")
    private LocalDate matchDate;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "batting_team", nullable = false, length = 120)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 120)
    private String bowlingTeam;

    @Column(name = "pre_runs", nullable = false)
    private int preRuns;

    @Column(name = "pre_wickets", nullable = false)
    private int preWickets;

    @Column(name = "legal_balls_elapsed", nullable = false)
    private int legalBallsElapsed;

    @Column(name = "overs_remaining")
    private Double oversRemaining;

    @Column(name = "target_runs")
    private Integer targetRuns;

    @Column(name = "runs_required")
    private Integer runsRequired;

    @Column(name = "required_run_rate")
    private Double requiredRunRate;

    @Column(name = "match_phase", nullable = false, length = 32)
    private String matchPhase;

    @Column(name = "decision_category", nullable = false, length = 48)
    private String decisionCategory;

    @Column(name = "bowler_chosen", nullable = false, length = 120)
    private String bowlerChosen;

    @Column(name = "bowler_overs_prior", nullable = false)
    private double bowlerOversPrior;

    @Column(name = "bowler_economy_prior")
    private Double bowlerEconomyPrior;

    @Column(name = "striker_name", nullable = false, length = 120)
    private String strikerName;

    @Column(name = "non_striker_name", nullable = false, length = 120)
    private String nonStrikerName;

    @Column(name = "available_bowlers_json", nullable = false, columnDefinition = "TEXT")
    private String availableBowlersJson;

    @Column(name = "subsequent_allocation_json", nullable = false, columnDefinition = "TEXT")
    private String subsequentAllocationJson;

    @Column(name = "pre_window_summary", length = 255)
    private String preWindowSummary;

    @Column(name = "over_runs_conceded", nullable = false)
    private int overRunsConceded;

    @Column(name = "over_wickets_taken", nullable = false)
    private int overWicketsTaken;

    @Column(name = "post_window_runs", nullable = false)
    private int postWindowRuns;

    @Column(name = "post_window_wickets", nullable = false)
    private int postWindowWickets;

    @Column(name = "chasing_won")
    private Boolean chasingWon;

    @Column(name = "final_result", length = 255)
    private String finalResult;

    @Column(name = "evidence_summary", nullable = false, columnDefinition = "TEXT")
    private String evidenceSummary;

    @Column(name = "missing_data_notes", nullable = false, columnDefinition = "TEXT")
    private String missingDataNotes;

    @Column(name = "confidence", nullable = false, length = 16)
    private String confidence;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected HistoricalTacticalEventEntity() {
    }

    public HistoricalTacticalEventEntity(
            UUID id, UUID matchId, String format, String competition, String season, LocalDate matchDate,
            int inningsNumber, int overNumber, String battingTeam, String bowlingTeam,
            int preRuns, int preWickets, int legalBallsElapsed, Double oversRemaining,
            Integer targetRuns, Integer runsRequired, Double requiredRunRate, String matchPhase,
            String decisionCategory, String bowlerChosen, double bowlerOversPrior, Double bowlerEconomyPrior,
            String strikerName, String nonStrikerName, String availableBowlersJson, String subsequentAllocationJson,
            String preWindowSummary, int overRunsConceded, int overWicketsTaken,
            int postWindowRuns, int postWindowWickets, Boolean chasingWon, String finalResult,
            String evidenceSummary, String missingDataNotes, String confidence, Instant createdAt
    ) {
        this.id = id;
        this.matchId = matchId;
        this.format = format;
        this.competition = competition;
        this.season = season;
        this.matchDate = matchDate;
        this.inningsNumber = inningsNumber;
        this.overNumber = overNumber;
        this.battingTeam = battingTeam;
        this.bowlingTeam = bowlingTeam;
        this.preRuns = preRuns;
        this.preWickets = preWickets;
        this.legalBallsElapsed = legalBallsElapsed;
        this.oversRemaining = oversRemaining;
        this.targetRuns = targetRuns;
        this.runsRequired = runsRequired;
        this.requiredRunRate = requiredRunRate;
        this.matchPhase = matchPhase;
        this.decisionCategory = decisionCategory;
        this.bowlerChosen = bowlerChosen;
        this.bowlerOversPrior = bowlerOversPrior;
        this.bowlerEconomyPrior = bowlerEconomyPrior;
        this.strikerName = strikerName;
        this.nonStrikerName = nonStrikerName;
        this.availableBowlersJson = availableBowlersJson;
        this.subsequentAllocationJson = subsequentAllocationJson;
        this.preWindowSummary = preWindowSummary;
        this.overRunsConceded = overRunsConceded;
        this.overWicketsTaken = overWicketsTaken;
        this.postWindowRuns = postWindowRuns;
        this.postWindowWickets = postWindowWickets;
        this.chasingWon = chasingWon;
        this.finalResult = finalResult;
        this.evidenceSummary = evidenceSummary;
        this.missingDataNotes = missingDataNotes;
        this.confidence = confidence;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public String getFormat() { return format; }
    public String getCompetition() { return competition; }
    public String getSeason() { return season; }
    public LocalDate getMatchDate() { return matchDate; }
    public int getInningsNumber() { return inningsNumber; }
    public int getOverNumber() { return overNumber; }
    public String getBattingTeam() { return battingTeam; }
    public String getBowlingTeam() { return bowlingTeam; }
    public int getPreRuns() { return preRuns; }
    public int getPreWickets() { return preWickets; }
    public int getLegalBallsElapsed() { return legalBallsElapsed; }
    public Double getOversRemaining() { return oversRemaining; }
    public Integer getTargetRuns() { return targetRuns; }
    public Integer getRunsRequired() { return runsRequired; }
    public Double getRequiredRunRate() { return requiredRunRate; }
    public String getMatchPhase() { return matchPhase; }
    public String getDecisionCategory() { return decisionCategory; }
    public String getBowlerChosen() { return bowlerChosen; }
    public double getBowlerOversPrior() { return bowlerOversPrior; }
    public Double getBowlerEconomyPrior() { return bowlerEconomyPrior; }
    public String getStrikerName() { return strikerName; }
    public String getNonStrikerName() { return nonStrikerName; }
    public String getAvailableBowlersJson() { return availableBowlersJson; }
    public String getSubsequentAllocationJson() { return subsequentAllocationJson; }
    public String getPreWindowSummary() { return preWindowSummary; }
    public int getOverRunsConceded() { return overRunsConceded; }
    public int getOverWicketsTaken() { return overWicketsTaken; }
    public int getPostWindowRuns() { return postWindowRuns; }
    public int getPostWindowWickets() { return postWindowWickets; }
    public Boolean getChasingWon() { return chasingWon; }
    public String getFinalResult() { return finalResult; }
    public String getEvidenceSummary() { return evidenceSummary; }
    public String getMissingDataNotes() { return missingDataNotes; }
    public String getConfidence() { return confidence; }
    public Instant getCreatedAt() { return createdAt; }
}
