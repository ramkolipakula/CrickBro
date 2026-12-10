package com.crickbro.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ai_conversations")
public class AiConversationEntity {

    @Id
    private UUID id;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "match_id", length = 120)
    private String matchId;

    @Column(name = "match_source", length = 24)
    private String matchSource;

    @Column(name = "player_context", length = 120)
    private String playerContext;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AiConversationEntity() {
    }

    public AiConversationEntity(
            UUID id, String title, String matchId, String matchSource,
            String playerContext, Instant createdAt, Instant updatedAt
    ) {
        this.id = id;
        this.title = title;
        this.matchId = matchId;
        this.matchSource = matchSource;
        this.playerContext = playerContext;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }
    public String getMatchSource() { return matchSource; }
    public void setMatchSource(String matchSource) { this.matchSource = matchSource; }
    public String getPlayerContext() { return playerContext; }
    public void setPlayerContext(String playerContext) { this.playerContext = playerContext; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
