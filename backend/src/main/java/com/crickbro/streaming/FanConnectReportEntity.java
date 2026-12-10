package com.crickbro.streaming;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fan_connect_reports")
public class FanConnectReportEntity {

    @Id
    private UUID id;

    @Column(name = "session_id", nullable = false, length = 120)
    private String sessionId;

    @Column(name = "report_type", nullable = false, length = 24)
    private String reportType;

    @Column(nullable = false, length = 120)
    private String reason;

    @Column(columnDefinition = "TEXT")
    private String details;

    @Column(name = "peer_alias", length = 80)
    private String peerAlias;

    @Column(name = "reporter_user_id")
    private UUID reporterUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FanConnectReportEntity() {
    }

    public FanConnectReportEntity(
            UUID id, String sessionId, String reportType, String reason,
            String details, String peerAlias, Instant createdAt
    ) {
        this.id = id;
        this.sessionId = sessionId;
        this.reportType = reportType;
        this.reason = reason;
        this.details = details;
        this.peerAlias = peerAlias;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getSessionId() { return sessionId; }
    public String getReportType() { return reportType; }
    public String getReason() { return reason; }
    public String getDetails() { return details; }
    public String getPeerAlias() { return peerAlias; }
    public UUID getReporterUserId() { return reporterUserId; }
    public void setReporterUserId(UUID reporterUserId) { this.reporterUserId = reporterUserId; }
    public Instant getCreatedAt() { return createdAt; }
}
