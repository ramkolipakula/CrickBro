package com.crickbro.persistence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchOutcomeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "matches")
public class MatchEntity {

    @Id
    private UUID id;

    @Column(name = "team_a", nullable = false, length = 120)
    private String teamA;

    @Column(name = "team_b", nullable = false, length = 120)
    private String teamB;

    @Column(name = "batting_first_team", nullable = false, length = 120)
    private String battingFirstTeam;

    @Column(name = "venue", length = 200)
    private String venue;

    @Column(name = "match_date")
    private LocalDate matchDate;

    @Column(name = "overs_per_innings")
    private Integer oversPerInnings;

    @Enumerated(EnumType.STRING)
    @Column(name = "format", nullable = false, length = 16)
    private MatchFormat format = MatchFormat.T20;

    @Column(name = "competition", length = 200)
    private String competition;

    @Column(name = "season", length = 32)
    private String season;

    @Column(name = "match_number", length = 64)
    private String matchNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome_type", nullable = false, length = 32)
    private MatchOutcomeType outcomeType = MatchOutcomeType.IN_PROGRESS;

    @Column(name = "winner_team", length = 120)
    private String winnerTeam;

    @Column(name = "result_summary", length = 255)
    private String resultSummary;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    @Column(name = "external_match_id", length = 120)
    private String externalMatchId;

    @Column(name = "cricsheet_match_id", length = 120)
    private String cricsheetMatchId;

    @Column(name = "canonical_match_key", length = 120, insertable = false, updatable = false)
    private String canonicalMatchKey;

    @Column(name = "tie_breaker_method", length = 24)
    private String tieBreakerMethod;

    @Column(name = "tie_breaker_winner", length = 120)
    private String tieBreakerWinner;

    @Column(name = "outcome_method", length = 24)
    private String outcomeMethod;

    @Column(name = "payload_sha256", length = 64)
    private String payloadSha256;

    @Column(name = "canonical_archive", nullable = false)
    private boolean canonicalArchive = true;

    @Column(name = "days_scheduled")
    private Integer daysScheduled;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @Column(name = "visibility", nullable = false, length = 16)
    private String visibility = "PRIVATE";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MatchEntity() {
    }

    public MatchEntity(
            UUID id,
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            int oversPerInnings,
            String source,
            String externalMatchId,
            Instant createdAt,
            Instant updatedAt
    ) {
        this(
                id, teamA, teamB, battingFirstTeam, venue, matchDate,
                oversPerInnings,
                oversPerInnings <= 20 ? MatchFormat.T20 : MatchFormat.ODI,
                null, null, null,
                MatchOutcomeType.IN_PROGRESS, null, null,
                source, externalMatchId, null, null, true, null,
                createdAt, updatedAt
        );
    }

    public MatchEntity(
            UUID id,
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            Integer oversPerInnings,
            MatchFormat format,
            String competition,
            String season,
            String matchNumber,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            String resultSummary,
            String source,
            String externalMatchId,
            String cricsheetMatchId,
            String payloadSha256,
            boolean canonicalArchive,
            Integer daysScheduled,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.teamA = teamA;
        this.teamB = teamB;
        this.battingFirstTeam = battingFirstTeam;
        this.venue = venue;
        this.matchDate = matchDate;
        this.oversPerInnings = oversPerInnings;
        this.format = format != null ? format : MatchFormat.T20;
        this.competition = competition;
        this.season = season;
        this.matchNumber = matchNumber;
        this.outcomeType = outcomeType != null ? outcomeType : MatchOutcomeType.IN_PROGRESS;
        this.winnerTeam = winnerTeam;
        this.resultSummary = resultSummary;
        this.source = source;
        this.externalMatchId = externalMatchId;
        this.cricsheetMatchId = cricsheetMatchId;
        this.payloadSha256 = payloadSha256;
        this.canonicalArchive = canonicalArchive;
        this.visibility = canonicalArchive ? "PUBLIC" : "PRIVATE";
        this.daysScheduled = daysScheduled;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public String getTeamA() { return teamA; }
    public String getTeamB() { return teamB; }
    public String getBattingFirstTeam() { return battingFirstTeam; }
    public String getVenue() { return venue; }
    public LocalDate getMatchDate() { return matchDate; }
    public Integer getOversPerInnings() { return oversPerInnings; }
    public MatchFormat getFormat() { return format; }
    public String getCompetition() { return competition; }
    public String getSeason() { return season; }
    public String getMatchNumber() { return matchNumber; }
    public MatchOutcomeType getOutcomeType() { return outcomeType; }
    public String getWinnerTeam() { return winnerTeam; }
    public String getResultSummary() { return resultSummary; }
    public String getSource() { return source; }
    public String getExternalMatchId() { return externalMatchId; }
    public String getCricsheetMatchId() { return cricsheetMatchId; }
    public String getCanonicalMatchKey() { return canonicalMatchKey; }
    public String getTieBreakerMethod() { return tieBreakerMethod; }
    public void setTieBreakerMethod(String tieBreakerMethod) { this.tieBreakerMethod = tieBreakerMethod; }
    public String getTieBreakerWinner() { return tieBreakerWinner; }
    public void setTieBreakerWinner(String tieBreakerWinner) { this.tieBreakerWinner = tieBreakerWinner; }
    public String getOutcomeMethod() { return outcomeMethod; }
    public void setOutcomeMethod(String outcomeMethod) { this.outcomeMethod = outcomeMethod; }
    public String getPayloadSha256() { return payloadSha256; }
    public boolean isCanonicalArchive() { return canonicalArchive; }
    public Integer getDaysScheduled() { return daysScheduled; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public void setCreatedByUserId(UUID createdByUserId) { this.createdByUserId = createdByUserId; }
    public String getVisibility() { return visibility; }
    public void setVisibility(String visibility) { this.visibility = visibility; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setOutcomeType(MatchOutcomeType outcomeType) { this.outcomeType = outcomeType; }
    public void setWinnerTeam(String winnerTeam) { this.winnerTeam = winnerTeam; }
    public void setResultSummary(String resultSummary) { this.resultSummary = resultSummary; }
    public void setCanonicalArchive(boolean canonicalArchive) { this.canonicalArchive = canonicalArchive; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
