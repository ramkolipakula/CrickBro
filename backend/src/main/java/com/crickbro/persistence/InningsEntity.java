package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "innings")
@SQLRestriction("is_super_over = false")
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

    @Column(name = "declared", nullable = false)
    private boolean declared = false;

    @Column(name = "forfeited", nullable = false)
    private boolean forfeited = false;

    @Column(name = "follow_on", nullable = false)
    private boolean followOn = false;

    @Column(name = "target_runs")
    private Integer targetRuns;

    @Column(name = "revised_max_legal_balls")
    private Integer revisedMaxLegalBalls;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected InningsEntity() {
    }

    public InningsEntity(UUID id, UUID matchId, int inningsNumber, String battingTeam, String bowlingTeam, Instant createdAt) {
        this(id, matchId, inningsNumber, battingTeam, bowlingTeam, false, false, false, null, createdAt);
    }

    public InningsEntity(
            UUID id,
            UUID matchId,
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            boolean declared,
            boolean forfeited,
            boolean followOn,
            Integer targetRuns,
            Instant createdAt
    ) {
        this.id = id;
        this.matchId = matchId;
        this.inningsNumber = inningsNumber;
        this.battingTeam = battingTeam;
        this.bowlingTeam = bowlingTeam;
        this.declared = declared;
        this.forfeited = forfeited;
        this.followOn = followOn;
        this.targetRuns = targetRuns;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public int getInningsNumber() { return inningsNumber; }
    public String getBattingTeam() { return battingTeam; }
    public String getBowlingTeam() { return bowlingTeam; }
    public boolean isDeclared() { return declared; }
    public boolean isForfeited() { return forfeited; }
    public boolean isFollowOn() { return followOn; }
    public Integer getTargetRuns() { return targetRuns; }
    public Integer getRevisedMaxLegalBalls() { return revisedMaxLegalBalls; }
    public Instant getCreatedAt() { return createdAt; }

    public void setBattingTeam(String battingTeam) { this.battingTeam = battingTeam; }
    public void setBowlingTeam(String bowlingTeam) { this.bowlingTeam = bowlingTeam; }
    public void setDeclared(boolean declared) { this.declared = declared; }
    public void setForfeited(boolean forfeited) { this.forfeited = forfeited; }
    public void setFollowOn(boolean followOn) { this.followOn = followOn; }
    public void setTargetRuns(Integer targetRuns) { this.targetRuns = targetRuns; }
    public void setRevisedMaxLegalBalls(Integer revisedMaxLegalBalls) { this.revisedMaxLegalBalls = revisedMaxLegalBalls; }
}
