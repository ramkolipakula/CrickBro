package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "player_aliases")
public class PlayerAliasEntity {

    @Id
    private UUID id;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "alias_name", nullable = false, length = 120)
    private String aliasName;

    @Column(name = "normalized_alias", nullable = false, length = 120)
    private String normalizedAlias;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PlayerAliasEntity() {
    }

    public PlayerAliasEntity(
            UUID id,
            UUID playerId,
            String aliasName,
            String normalizedAlias,
            String source,
            Instant createdAt
    ) {
        this.id = id;
        this.playerId = playerId;
        this.aliasName = aliasName;
        this.normalizedAlias = normalizedAlias;
        this.source = source;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getPlayerId() { return playerId; }
    public String getAliasName() { return aliasName; }
    public String getNormalizedAlias() { return normalizedAlias; }
    public String getSource() { return source; }
    public Instant getCreatedAt() { return createdAt; }
}
