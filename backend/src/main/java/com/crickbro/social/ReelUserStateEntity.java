package com.crickbro.social;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reel_user_states")
public class ReelUserStateEntity {

    @Id
    private UUID id;

    @Column(name = "reel_id", nullable = false)
    private UUID reelId;

    @Column(name = "client_id", nullable = false, length = 120)
    private String clientId;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(nullable = false)
    private boolean liked;

    @Column(nullable = false)
    private boolean saved;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReelUserStateEntity() {
    }

    public ReelUserStateEntity(UUID id, UUID reelId, String clientId, boolean liked, boolean saved, Instant updatedAt) {
        this.id = id;
        this.reelId = reelId;
        this.clientId = clientId;
        this.liked = liked;
        this.saved = saved;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public UUID getReelId() { return reelId; }
    public String getClientId() { return clientId; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public boolean isLiked() { return liked; }
    public void setLiked(boolean liked) { this.liked = liked; }
    public boolean isSaved() { return saved; }
    public void setSaved(boolean saved) { this.saved = saved; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
