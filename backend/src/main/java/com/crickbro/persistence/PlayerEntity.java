package com.crickbro.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "players")
public class PlayerEntity {

    @Id
    private UUID id;

    @Column(name = "cricsheet_person_id", unique = true, length = 64)
    private String cricsheetPersonId;

    @Column(name = "canonical_name", nullable = false, length = 120)
    private String canonicalName;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "normalized_name", nullable = false, length = 120)
    private String normalizedName;

    @Column(name = "country", length = 80)
    private String country;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PlayerEntity() {
    }

    public PlayerEntity(
            UUID id,
            String cricsheetPersonId,
            String canonicalName,
            String displayName,
            String normalizedName,
            String country,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.cricsheetPersonId = cricsheetPersonId;
        this.canonicalName = canonicalName;
        this.displayName = displayName;
        this.normalizedName = normalizedName;
        this.country = country;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public String getCricsheetPersonId() { return cricsheetPersonId; }
    public String getCanonicalName() { return canonicalName; }
    public String getDisplayName() { return displayName; }
    public String getNormalizedName() { return normalizedName; }
    public String getCountry() { return country; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setCricsheetPersonId(String cricsheetPersonId) { this.cricsheetPersonId = cricsheetPersonId; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
