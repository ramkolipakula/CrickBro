package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    @Column(name = "overs_per_innings", nullable = false)
    private int oversPerInnings;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    @Column(name = "external_match_id", length = 120)
    private String externalMatchId;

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
        this.id = id;
        this.teamA = teamA;
        this.teamB = teamB;
        this.battingFirstTeam = battingFirstTeam;
        this.venue = venue;
        this.matchDate = matchDate;
        this.oversPerInnings = oversPerInnings;
        this.source = source;
        this.externalMatchId = externalMatchId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public String getTeamA() { return teamA; }
    public String getTeamB() { return teamB; }
    public String getBattingFirstTeam() { return battingFirstTeam; }
    public String getVenue() { return venue; }
    public LocalDate getMatchDate() { return matchDate; }
    public int getOversPerInnings() { return oversPerInnings; }
    public String getSource() { return source; }
    public String getExternalMatchId() { return externalMatchId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
