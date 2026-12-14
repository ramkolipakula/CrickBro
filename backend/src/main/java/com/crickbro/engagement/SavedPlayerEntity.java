package com.crickbro.engagement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saved_players")
public class SavedPlayerEntity {

    @Id
    private UUID id;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "player_name", nullable = false, length = 160)
    private String playerName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SavedPlayerEntity() {
    }

    public SavedPlayerEntity(UUID id, UUID ownerUserId, String playerName, Instant createdAt) {
        this.id = id;
        this.ownerUserId = ownerUserId;
        this.playerName = playerName;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public String getPlayerName() { return playerName; }
    public Instant getCreatedAt() { return createdAt; }
}
