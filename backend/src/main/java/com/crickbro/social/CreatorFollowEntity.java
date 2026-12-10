package com.crickbro.social;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "creator_follows")
public class CreatorFollowEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "creator_handle", nullable = false, length = 80)
    private String creatorHandle;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CreatorFollowEntity() {
    }

    public CreatorFollowEntity(UUID id, UUID userId, String creatorHandle, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.creatorHandle = creatorHandle;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getCreatorHandle() { return creatorHandle; }
    public Instant getCreatedAt() { return createdAt; }
}
