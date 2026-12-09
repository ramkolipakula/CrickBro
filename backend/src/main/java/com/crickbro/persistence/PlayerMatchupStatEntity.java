package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "player_matchup_stats")
public class PlayerMatchupStatEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "batter_player_id")
    private UUID batterPlayerId;

    @Column(name = "bowler_player_id")
    private UUID bowlerPlayerId;

    @Column(name = "batter_name", nullable = false, length = 120)
    private String batterName;

    @Column(name = "bowler_name", nullable = false, length = 120)
    private String bowlerName;

    @Column(name = "batter_runs", nullable = false)
    private int batterRuns;

    @Column(name = "legal_balls", nullable = false)
    private int legalBalls;

    @Column(name = "balls_faced", nullable = false)
    private int ballsFaced;

    @Column(name = "dot_balls", nullable = false)
    private int dotBalls;

    @Column(name = "fours", nullable = false)
    private int fours;

    @Column(name = "sixes", nullable = false)
    private int sixes;

    @Column(name = "dismissals", nullable = false)
    private int dismissals;

    @Column(name = "non_bowler_dismissals", nullable = false)
    private int nonBowlerDismissals;

    @Column(name = "dismissal_types_json", nullable = false, columnDefinition = "TEXT")
    private String dismissalTypesJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PlayerMatchupStatEntity() {
    }

    public PlayerMatchupStatEntity(
            UUID id,
            UUID matchId,
            int inningsNumber,
            UUID batterPlayerId,
            UUID bowlerPlayerId,
            String batterName,
            String bowlerName,
            int batterRuns,
            int legalBalls,
            int ballsFaced,
            int dotBalls,
            int fours,
            int sixes,
            int dismissals,
            int nonBowlerDismissals,
            String dismissalTypesJson,
            Instant createdAt
    ) {
        this.id = id;
        this.matchId = matchId;
        this.inningsNumber = inningsNumber;
        this.batterPlayerId = batterPlayerId;
        this.bowlerPlayerId = bowlerPlayerId;
        this.batterName = batterName;
        this.bowlerName = bowlerName;
        this.batterRuns = batterRuns;
        this.legalBalls = legalBalls;
        this.ballsFaced = ballsFaced;
        this.dotBalls = dotBalls;
        this.fours = fours;
        this.sixes = sixes;
        this.dismissals = dismissals;
        this.nonBowlerDismissals = nonBowlerDismissals;
        this.dismissalTypesJson = dismissalTypesJson;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public int getInningsNumber() { return inningsNumber; }
    public UUID getBatterPlayerId() { return batterPlayerId; }
    public UUID getBowlerPlayerId() { return bowlerPlayerId; }
    public String getBatterName() { return batterName; }
    public String getBowlerName() { return bowlerName; }
    public int getBatterRuns() { return batterRuns; }
    public int getLegalBalls() { return legalBalls; }
    public int getBallsFaced() { return ballsFaced; }
    public int getDotBalls() { return dotBalls; }
    public int getFours() { return fours; }
    public int getSixes() { return sixes; }
    public int getDismissals() { return dismissals; }
    public int getNonBowlerDismissals() { return nonBowlerDismissals; }
    public String getDismissalTypesJson() { return dismissalTypesJson; }
    public Instant getCreatedAt() { return createdAt; }
}
