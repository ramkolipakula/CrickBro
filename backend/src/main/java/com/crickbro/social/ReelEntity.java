package com.crickbro.social;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reels")
public class ReelEntity {

    @Id
    private UUID id;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(name = "creator_name", nullable = false, length = 120)
    private String creatorName;

    @Column(name = "creator_handle", nullable = false, length = 80)
    private String creatorHandle;

    @Column(name = "creator_initials", nullable = false, length = 8)
    private String creatorInitials;

    @Column(name = "creator_bio", nullable = false, length = 255)
    private String creatorBio;

    @Column(name = "creator_followers", nullable = false)
    private int creatorFollowers;

    @Column(nullable = false, length = 180)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String caption;

    @Column(name = "match_tag", nullable = false, length = 120)
    private String matchTag;

    @Column(nullable = false, length = 48)
    private String category;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    @Column(name = "thumbnail_key", nullable = false, length = 80)
    private String thumbnailKey;

    @Column(name = "likes_count", nullable = false)
    private int likesCount;

    @Column(name = "comments_count", nullable = false)
    private int commentsCount;

    @Column(name = "shares_count", nullable = false)
    private int sharesCount;

    @Column(name = "views_count", nullable = false)
    private int viewsCount;

    @Column(name = "following_creator", nullable = false)
    private boolean followingCreator;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ReelEntity() {
    }

    public ReelEntity(
            UUID id, String creatorName, String creatorHandle, String creatorInitials,
            String creatorBio, int creatorFollowers, String title, String caption,
            String matchTag, String category, int durationSeconds, String thumbnailKey,
            int likesCount, int commentsCount, int sharesCount, int viewsCount,
            boolean followingCreator, Instant createdAt
    ) {
        this.id = id;
        this.creatorName = creatorName;
        this.creatorHandle = creatorHandle;
        this.creatorInitials = creatorInitials;
        this.creatorBio = creatorBio;
        this.creatorFollowers = creatorFollowers;
        this.title = title;
        this.caption = caption;
        this.matchTag = matchTag;
        this.category = category;
        this.durationSeconds = durationSeconds;
        this.thumbnailKey = thumbnailKey;
        this.likesCount = likesCount;
        this.commentsCount = commentsCount;
        this.sharesCount = sharesCount;
        this.viewsCount = viewsCount;
        this.followingCreator = followingCreator;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getCreatorName() { return creatorName; }
    public String getCreatorHandle() { return creatorHandle; }
    public String getCreatorInitials() { return creatorInitials; }
    public String getCreatorBio() { return creatorBio; }
    public int getCreatorFollowers() { return creatorFollowers; }
    public String getTitle() { return title; }
    public String getCaption() { return caption; }
    public String getMatchTag() { return matchTag; }
    public String getCategory() { return category; }
    public int getDurationSeconds() { return durationSeconds; }
    public String getThumbnailKey() { return thumbnailKey; }
    public int getLikesCount() { return likesCount; }
    public void setLikesCount(int likesCount) { this.likesCount = likesCount; }
    public int getCommentsCount() { return commentsCount; }
    public void setCommentsCount(int commentsCount) { this.commentsCount = commentsCount; }
    public int getSharesCount() { return sharesCount; }
    public void setSharesCount(int sharesCount) { this.sharesCount = sharesCount; }
    public int getViewsCount() { return viewsCount; }
    public boolean isFollowingCreator() { return followingCreator; }
    public void setFollowingCreator(boolean followingCreator) { this.followingCreator = followingCreator; }
    public void setCreatorFollowers(int creatorFollowers) { this.creatorFollowers = creatorFollowers; }
    public Instant getCreatedAt() { return createdAt; }
}
