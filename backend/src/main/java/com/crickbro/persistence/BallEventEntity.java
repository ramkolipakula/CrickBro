package com.crickbro.persistence;

import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ball_events")
@SQLRestriction("is_super_over = false")
public class BallEventEntity {

    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, length = 160)
    private String idempotencyKey;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "event_sequence", nullable = false)
    private int eventSequence;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "ball_number", nullable = false)
    private int ballNumber;

    @Column(name = "batter", nullable = false, length = 120)
    private String batter;

    @Column(name = "non_striker", nullable = false, length = 120)
    private String nonStriker;

    @Column(name = "bowler", nullable = false, length = 120)
    private String bowler;

    @Column(name = "batter_player_id")
    private UUID batterPlayerId;

    @Column(name = "non_striker_player_id")
    private UUID nonStrikerPlayerId;

    @Column(name = "bowler_player_id")
    private UUID bowlerPlayerId;

    @Column(name = "dismissed_player_id")
    private UUID dismissedPlayerId;

    @Column(name = "batter_runs", nullable = false)
    private int batterRuns;

    @Column(name = "extras", nullable = false)
    private int extras;

    @Enumerated(EnumType.STRING)
    @Column(name = "extra_type", nullable = false, length = 24)
    private ExtraType extraType;

    @Column(name = "wides_runs", nullable = false)
    private int widesRuns;

    @Column(name = "noballs_runs", nullable = false)
    private int noballsRuns;

    @Column(name = "byes_runs", nullable = false)
    private int byesRuns;

    @Column(name = "legbyes_runs", nullable = false)
    private int legbyesRuns;

    @Column(name = "penalty_runs", nullable = false)
    private int penaltyRuns;

    @Column(name = "total_runs", nullable = false)
    private int totalRuns;

    @Column(name = "legal_delivery", nullable = false)
    private boolean legalDelivery;

    @Column(name = "non_boundary", nullable = false)
    private boolean nonBoundary = false;

    @Column(name = "wicket", nullable = false)
    private boolean wicket;

    @Enumerated(EnumType.STRING)
    @Column(name = "dismissal_type", length = 32)
    private DismissalType dismissalType;

    @Column(name = "dismissed_batter", length = 120)
    private String dismissedBatter;

    @Column(name = "next_batter", length = 120)
    private String nextBatter;

    @Column(name = "fielder_names", length = 255)
    private String fielderNames;

    @Column(name = "event_timestamp", nullable = false)
    private Instant eventTimestamp;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BallEventEntity() {
    }

    public static BallEventEntity fromDomain(BallEvent event, Instant createdAt) {
        BallEventEntity entity = new BallEventEntity();
        entity.id = event.eventId();
        entity.idempotencyKey = event.idempotencyKey();
        entity.matchId = event.matchId();
        entity.inningsNumber = event.inningsNumber();
        entity.eventSequence = event.eventSequence();
        entity.overNumber = event.overNumber();
        entity.ballNumber = event.ballNumber();
        entity.batter = event.batter();
        entity.nonStriker = event.nonStriker();
        entity.bowler = event.bowler();
        entity.batterPlayerId = event.batterPlayerId();
        entity.nonStrikerPlayerId = event.nonStrikerPlayerId();
        entity.bowlerPlayerId = event.bowlerPlayerId();
        entity.dismissedPlayerId = event.dismissedPlayerId();
        entity.batterRuns = event.batterRuns();
        entity.extras = event.extras();
        entity.extraType = event.extraType();
        entity.widesRuns = event.effectiveWidesRuns();
        entity.noballsRuns = event.effectiveNoballsRuns();
        entity.byesRuns = event.effectiveByesRuns();
        entity.legbyesRuns = event.effectiveLegbyesRuns();
        entity.penaltyRuns = event.effectivePenaltyRuns();
        entity.totalRuns = event.totalRuns();
        entity.legalDelivery = event.legalDelivery();
        entity.wicket = event.wicket();
        entity.dismissalType = event.dismissalType();
        entity.dismissedBatter = event.dismissedBatter();
        entity.nextBatter = event.nextBatter();
        entity.fielderNames = event.fielderNames();
        entity.eventTimestamp = event.eventTimestamp();
        entity.createdAt = createdAt;
        return entity;
    }

    public BallEvent toDomain() {
        return new BallEvent(
                id,
                idempotencyKey,
                matchId,
                inningsNumber,
                eventSequence,
                overNumber,
                ballNumber,
                batter,
                nonStriker,
                bowler,
                batterRuns,
                extras,
                extraType,
                totalRuns,
                legalDelivery,
                wicket,
                dismissalType,
                dismissedBatter,
                nextBatter,
                eventTimestamp,
                widesRuns,
                noballsRuns,
                byesRuns,
                legbyesRuns,
                penaltyRuns,
                fielderNames,
                batterPlayerId,
                nonStrikerPlayerId,
                bowlerPlayerId,
                dismissedPlayerId
        );
    }

    public UUID getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public UUID getMatchId() { return matchId; }
    public int getInningsNumber() { return inningsNumber; }
    public int getEventSequence() { return eventSequence; }
    public int getOverNumber() { return overNumber; }
    public int getBallNumber() { return ballNumber; }
    public String getBatter() { return batter; }
    public String getNonStriker() { return nonStriker; }
    public String getBowler() { return bowler; }
    public UUID getBatterPlayerId() { return batterPlayerId; }
    public UUID getNonStrikerPlayerId() { return nonStrikerPlayerId; }
    public UUID getBowlerPlayerId() { return bowlerPlayerId; }
    public UUID getDismissedPlayerId() { return dismissedPlayerId; }
    public int getBatterRuns() { return batterRuns; }
    public int getExtras() { return extras; }
    public ExtraType getExtraType() { return extraType; }
    public int getWidesRuns() { return widesRuns; }
    public int getNoballsRuns() { return noballsRuns; }
    public int getByesRuns() { return byesRuns; }
    public int getLegbyesRuns() { return legbyesRuns; }
    public int getPenaltyRuns() { return penaltyRuns; }
    public int getTotalRuns() { return totalRuns; }
    public boolean isLegalDelivery() { return legalDelivery; }
    public boolean isNonBoundary() { return nonBoundary; }
    public void setNonBoundary(boolean nonBoundary) { this.nonBoundary = nonBoundary; }
    public boolean isWicket() { return wicket; }
    public DismissalType getDismissalType() { return dismissalType; }
    public String getDismissedBatter() { return dismissedBatter; }
    public String getNextBatter() { return nextBatter; }
    public String getFielderNames() { return fielderNames; }
    public Instant getEventTimestamp() { return eventTimestamp; }
    public Instant getCreatedAt() { return createdAt; }
}
