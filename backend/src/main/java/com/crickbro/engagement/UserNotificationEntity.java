package com.crickbro.engagement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_notifications")
public class UserNotificationEntity {

    @Id
    private UUID id;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(nullable = false, length = 64)
    private String category;

    @Column(name = "match_id", length = 120)
    private String matchId;

    @Column(name = "is_read", nullable = false)
    private boolean isRead;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected UserNotificationEntity() {
    }

    public UserNotificationEntity(
            UUID id, UUID ownerUserId, String title, String body,
            String category, String matchId, boolean isRead, Instant createdAt
    ) {
        this.id = id;
        this.ownerUserId = ownerUserId;
        this.title = title;
        this.body = body;
        this.category = category;
        this.matchId = matchId;
        this.isRead = isRead;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public String getCategory() { return category; }
    public String getMatchId() { return matchId; }
    public boolean isRead() { return isRead; }
    public Instant getCreatedAt() { return createdAt; }
    public void setRead(boolean read) { isRead = read; }
}
