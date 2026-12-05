package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "replay_sessions")
public class ReplaySessionEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "mode", nullable = false, length = 32)
    private String mode;

    @Column(name = "speed_ms", nullable = false)
    private int speedMs;

    @Column(name = "current_position", nullable = false)
    private int currentPosition;

    @Column(name = "total_events", nullable = false)
    private int totalEvents;

    @Column(name = "source_name", length = 255)
    private String sourceName;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReplaySessionEntity() {
    }

    public ReplaySessionEntity(
            UUID id,
            UUID matchId,
            String status,
            String mode,
            int speedMs,
            int currentPosition,
            int totalEvents,
            String sourceName,
            String payloadJson,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.matchId = matchId;
        this.status = status;
        this.mode = mode;
        this.speedMs = speedMs;
        this.currentPosition = currentPosition;
        this.totalEvents = totalEvents;
        this.sourceName = sourceName;
        this.payloadJson = payloadJson;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public String getStatus() { return status; }
    public String getMode() { return mode; }
    public int getSpeedMs() { return speedMs; }
    public int getCurrentPosition() { return currentPosition; }
    public int getTotalEvents() { return totalEvents; }
    public String getSourceName() { return sourceName; }
    public String getPayloadJson() { return payloadJson; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setStatus(String status) { this.status = status; }
    public void setMode(String mode) { this.mode = mode; }
    public void setSpeedMs(int speedMs) { this.speedMs = speedMs; }
    public void setCurrentPosition(int currentPosition) { this.currentPosition = currentPosition; }
    public void setTotalEvents(int totalEvents) { this.totalEvents = totalEvents; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
