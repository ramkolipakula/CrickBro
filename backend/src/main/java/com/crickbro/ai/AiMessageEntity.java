package com.crickbro.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ai_messages")
public class AiMessageEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(nullable = false, length = 24)
    private String role;

    @Column(length = 200)
    private String headline;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "key_factor", length = 255)
    private String keyFactor;

    @Column(name = "evidence_bullets_json", nullable = false, columnDefinition = "TEXT")
    private String evidenceBulletsJson;

    @Column(name = "response_mode", nullable = false, length = 32)
    private String responseMode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AiMessageEntity() {
    }

    public AiMessageEntity(
            UUID id, UUID conversationId, String role, String headline,
            String content, String keyFactor, String evidenceBulletsJson,
            String responseMode, Instant createdAt
    ) {
        this.id = id;
        this.conversationId = conversationId;
        this.role = role;
        this.headline = headline;
        this.content = content;
        this.keyFactor = keyFactor;
        this.evidenceBulletsJson = evidenceBulletsJson;
        this.responseMode = responseMode;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getConversationId() { return conversationId; }
    public String getRole() { return role; }
    public String getHeadline() { return headline; }
    public String getContent() { return content; }
    public String getKeyFactor() { return keyFactor; }
    public String getEvidenceBulletsJson() { return evidenceBulletsJson; }
    public String getResponseMode() { return responseMode; }
    public Instant getCreatedAt() { return createdAt; }
}
