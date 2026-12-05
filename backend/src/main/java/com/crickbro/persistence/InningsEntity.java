package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "innings")
public class InningsEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "batting_team", nullable = false, length = 120)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 120)
    private String bowlingTeam;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected InningsEntity() {
    }

    public InningsEntity(UUID id, UUID matchId, int inningsNumber, String battingTeam, String bowlingTeam, Instant createdAt) {
        this.id = id;
        this.matchId = matchId;
        this.inningsNumber = inningsNumber;
        this.battingTeam = battingTeam;
        this.bowlingTeam = bowlingTeam;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public int getInningsNumber() { return inningsNumber; }
    public String getBattingTeam() { return battingTeam; }
    public String getBowlingTeam() { return bowlingTeam; }
    public Instant getCreatedAt() { return createdAt; }
}
