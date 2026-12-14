package com.crickbro.engagement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saved_matches")
public class SavedMatchEntity {

    @Id
    private UUID id;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "match_id", nullable = false, length = 120)
    private String matchId;

    @Column(name = "match_source", nullable = false, length = 32)
    private String matchSource;

    @Column(length = 200)
    private String title;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SavedMatchEntity() {
    }

    public SavedMatchEntity(UUID id, UUID ownerUserId, String matchId, String matchSource, String title, Instant createdAt) {
        this.id = id;
        this.ownerUserId = ownerUserId;
        this.matchId = matchId;
        this.matchSource = matchSource;
        this.title = title;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public String getMatchId() { return matchId; }
    public String getMatchSource() { return matchSource; }
    public String getTitle() { return title; }
    public Instant getCreatedAt() { return createdAt; }
}
