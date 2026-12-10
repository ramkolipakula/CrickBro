package com.crickbro.discovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_preferences")
public class UserPreferenceEntity {

    @Id
    @Column(name = "client_id", length = 120)
    private String clientId;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(nullable = false, length = 160)
    private String email;

    @Column(name = "favorite_teams_json", nullable = false, columnDefinition = "TEXT")
    private String favoriteTeamsJson;

    @Column(name = "favorite_players_json", nullable = false, columnDefinition = "TEXT")
    private String favoritePlayersJson;

    @Column(name = "notifications_enabled", nullable = false)
    private boolean notificationsEnabled;

    @Column(name = "streaming_quality", nullable = false, length = 32)
    private String streamingQuality;

    @Column(name = "data_saver", nullable = false)
    private boolean dataSaver;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserPreferenceEntity() {
    }

    public UserPreferenceEntity(
            String clientId, String displayName, String email,
            String favoriteTeamsJson, String favoritePlayersJson,
            boolean notificationsEnabled, String streamingQuality,
            boolean dataSaver, Instant updatedAt
    ) {
        this.clientId = clientId;
        this.displayName = displayName;
        this.email = email;
        this.favoriteTeamsJson = favoriteTeamsJson;
        this.favoritePlayersJson = favoritePlayersJson;
        this.notificationsEnabled = notificationsEnabled;
        this.streamingQuality = streamingQuality;
        this.dataSaver = dataSaver;
        this.updatedAt = updatedAt;
    }

    public String getClientId() { return clientId; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getFavoriteTeamsJson() { return favoriteTeamsJson; }
    public void setFavoriteTeamsJson(String favoriteTeamsJson) { this.favoriteTeamsJson = favoriteTeamsJson; }
    public String getFavoritePlayersJson() { return favoritePlayersJson; }
    public void setFavoritePlayersJson(String favoritePlayersJson) { this.favoritePlayersJson = favoritePlayersJson; }
    public boolean isNotificationsEnabled() { return notificationsEnabled; }
    public void setNotificationsEnabled(boolean notificationsEnabled) { this.notificationsEnabled = notificationsEnabled; }
    public String getStreamingQuality() { return streamingQuality; }
    public void setStreamingQuality(String streamingQuality) { this.streamingQuality = streamingQuality; }
    public boolean isDataSaver() { return dataSaver; }
    public void setDataSaver(boolean dataSaver) { this.dataSaver = dataSaver; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
