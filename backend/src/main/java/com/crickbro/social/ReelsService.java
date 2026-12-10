package com.crickbro.social;

import com.crickbro.persistence.UserProfileEntity;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.ResourceNotFoundException;
import com.crickbro.streaming.FanConnectReportEntity;
import com.crickbro.streaming.FanConnectReportRepository;
import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ReelsService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    private static final UUID DEMO_SEEDER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ReelRepository reelRepository;
    private final ReelCommentRepository commentRepository;
    private final ReelUserStateRepository userStateRepository;
    private final CreatorFollowRepository creatorFollowRepository;
    private final UserProfileRepository userProfileRepository;
    private final FanConnectReportRepository reportRepository;
    private final TransactionTemplate transactionTemplate;
    private final boolean seedDemoData;

    @Autowired
    public ReelsService(
            ReelRepository reelRepository,
            ReelCommentRepository commentRepository,
            ReelUserStateRepository userStateRepository,
            CreatorFollowRepository creatorFollowRepository,
            UserProfileRepository userProfileRepository,
            FanConnectReportRepository reportRepository,
            PlatformTransactionManager transactionManager,
            @Value("${crickbro.seed.demo-data:false}") boolean seedDemoData
    ) {
        this.reelRepository = reelRepository;
        this.commentRepository = commentRepository;
        this.userStateRepository = userStateRepository;
        this.creatorFollowRepository = creatorFollowRepository;
        this.userProfileRepository = userProfileRepository;
        this.reportRepository = reportRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.seedDemoData = seedDemoData;
    }

    @PostConstruct
    public void seedInitialReelsIfEmpty() {
        if (!seedDemoData) {
            return;
        }
        CurrentUserContext.runAs(DEMO_SEEDER_USER_ID, () -> transactionTemplate.executeWithoutResult(status -> {
            if (reelRepository.count() > 0) {
                return;
            }
            Instant now = Instant.now();
            if (userProfileRepository.findById(DEMO_SEEDER_USER_ID).isEmpty()) {
                userProfileRepository.save(new UserProfileEntity(
                        DEMO_SEEDER_USER_ID, "demo@crickbro.local", "CrickBro Demo Seeder", now, now));
            }
        List<ReelEntity> seeds = List.of(
                new ReelEntity(
                        UUID.randomUUID(),
                        "Rohit Sharma",
                        "rohit_sharma",
                        "RS",
                        "Opening batter & shot selection breakdowns",
                        284000,
                        "That pull shot. That sound.",
                        "A textbook pull shot under pressure.",
                        "IND v AUS · 2nd ODI",
                        "HIGHLIGHTS",
                        18,
                        "batsman_action",
                        18400,
                        642,
                        1200,
                        920000,
                        true,
                        now.minus(1, ChronoUnit.HOURS)
                ),
                new ReelEntity(
                        UUID.randomUUID(),
                        "Aarav's Cricket",
                        "aarav_cricket",
                        "AC",
                        "Frame-by-frame batting mechanics and match tactical clips",
                        112000,
                        "The perfect cover drive, frame by frame",
                        "Head position, front foot alignment, and soft hands through the off side.",
                        "IND v AUS · 2nd ODI",
                        "PLAYER_MOMENTS",
                        21,
                        "batsman_field",
                        3200,
                        128,
                        410,
                        245000,
                        true,
                        now.minus(3, ChronoUnit.HOURS)
                ),
                new ReelEntity(
                        UUID.randomUUID(),
                        "Spin Lab",
                        "spin_lab",
                        "SL",
                        "Wrist-spin drift, seam angle, and matchup telemetry",
                        86400,
                        "Reading Zampa's googly from the hand",
                        "Watch the wrist snap and seam orientation on a slowing middle-overs deck.",
                        "IND v AUS · Middle Overs",
                        "TACTICAL",
                        34,
                        "stadium_day",
                        7450,
                        315,
                        890,
                        512000,
                        false,
                        now.minus(6, ChronoUnit.HOURS)
                ),
                new ReelEntity(
                        UUID.randomUUID(),
                        "Pace Telemetry",
                        "pace_telemetry",
                        "PT",
                        "Death-overs yorkers, cutters, and field placement analysis",
                        154000,
                        "Best yorkers of the night",
                        "Targeting base of middle and leg stump when batters back away in over 19.",
                        "T20 World Series",
                        "TACTICAL",
                        28,
                        "stadium_night",
                        12900,
                        490,
                        1640,
                        1200000,
                        false,
                        now.minus(12, ChronoUnit.HOURS)
                )
        );
        for (ReelEntity seed : seeds) {
            seed.setOwnerUserId(DEMO_SEEDER_USER_ID);
        }
        reelRepository.saveAll(seeds);
        }));
    }

    @Transactional(readOnly = true)
    public List<ReelDto> listReels(String tab, String category, String query, String clientId) {
        return listReels(tab, category, query, clientId, 0, MAX_PAGE_SIZE).getContent();
    }

    @Transactional(readOnly = true)
    public Page<ReelDto> listReels(String tab, String category, String query, String ignoredClientId, int page, int size) {
        Map<UUID, ReelUserStateEntity> states = CurrentUserContext.currentUserId()
                .map(uid -> userStateRepository.findByOwnerUserId(uid).stream()
                        .collect(Collectors.toMap(ReelUserStateEntity::getReelId, s -> s, (a, b) -> a)))
                .orElse(Map.of());

        String normCat = category != null ? category.trim().toUpperCase(Locale.ROOT) : "";
        if ("ALL".equals(normCat)) {
            normCat = "";
        }
        String normQuery = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String normTab = tab != null ? tab.trim().toLowerCase(Locale.ROOT) : "for_you";
        boolean followingOnly = "following".equals(normTab);
        Sort sort = "trending".equals(normTab)
                ? Sort.by(Sort.Order.desc("likesCount"), Sort.Order.desc("createdAt"))
                : Sort.by(Sort.Order.desc("createdAt"));

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        return reelRepository
                .findFilteredReels(followingOnly, normCat, normQuery, PageRequest.of(safePage, safeSize, sort))
                .map(r -> toDto(r, states.get(r.getId())));
    }

    @Transactional
    public ReelDto createReel(CreateReelRequest req, String ignoredClientId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String creatorName = req.creatorName() != null && !req.creatorName().isBlank()
                ? req.creatorName().trim()
                : "CrickBro Fan";
        String handle = req.creatorHandle() != null && !req.creatorHandle().isBlank()
                ? req.creatorHandle().trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_")
                : "crickbro_fan";
        String initials = abbreviate(creatorName);
        ReelEntity entity = new ReelEntity(
                UUID.randomUUID(),
                creatorName,
                handle,
                initials,
                "Cricket creator on CrickBro",
                1280,
                req.title().trim(),
                req.caption().trim(),
                req.matchTag() != null && !req.matchTag().isBlank() ? req.matchTag().trim() : "CrickBro Original",
                req.category() != null && !req.category().isBlank() ? req.category().trim().toUpperCase(Locale.ROOT) : "HIGHLIGHTS",
                req.durationSeconds() != null ? Math.max(5, Math.min(180, req.durationSeconds())) : 24,
                req.thumbnailKey() != null && !req.thumbnailKey().isBlank() ? req.thumbnailKey().trim() : "batsman_action",
                1,
                0,
                0,
                1,
                true,
                Instant.now()
        );
        entity.setOwnerUserId(userId);
        reelRepository.save(entity);
        return toDto(entity, null);
    }

    @Transactional
    public ReelDto toggleLike(UUID reelId, String ignoredClientId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        ReelEntity reel = findReel(reelId);
        ReelUserStateEntity state = getOrCreateStateForUser(reelId, userId);
        boolean next = !state.isLiked();
        state.setLiked(next);
        state.setUpdatedAt(Instant.now());
        userStateRepository.save(state);

        reel.setLikesCount(Math.max(0, reel.getLikesCount() + (next ? 1 : -1)));
        reelRepository.save(reel);
        return toDto(reel, state);
    }

    @Transactional
    public ReelDto toggleSave(UUID reelId, String ignoredClientId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        ReelEntity reel = findReel(reelId);
        ReelUserStateEntity state = getOrCreateStateForUser(reelId, userId);
        state.setSaved(!state.isSaved());
        state.setUpdatedAt(Instant.now());
        userStateRepository.save(state);
        return toDto(reel, state);
    }

    @Transactional
    public ReelDto incrementShare(UUID reelId, String ignoredClientId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        ReelEntity reel = findReel(reelId);
        reel.setSharesCount(reel.getSharesCount() + 1);
        reelRepository.save(reel);
        ReelUserStateEntity state = userStateRepository.findByReelIdAndOwnerUserId(reelId, userId).orElse(null);
        return toDto(reel, state);
    }

    @Transactional(readOnly = true)
    public List<ReelCommentDto> listComments(UUID reelId) {
        return listComments(reelId, 0, MAX_PAGE_SIZE).getContent();
    }

    @Transactional(readOnly = true)
    public Page<ReelCommentDto> listComments(UUID reelId, int page, int size) {
        findReel(reelId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return commentRepository
                .findByReelIdOrderByCreatedAtDesc(reelId, PageRequest.of(safePage, safeSize))
                .map(c -> new ReelCommentDto(c.getId(), c.getReelId(), c.getAuthorName(), c.getBody(), c.getCreatedAt()));
    }

    @Transactional
    public Map<String, String> reportReel(UUID reelId, ReportReelRequest request) {
        findReel(reelId);
        String reason = request.reason().trim();
        String details = request.details() != null ? request.details().trim() : "";
        reportRepository.save(new FanConnectReportEntity(
                UUID.randomUUID(), "reel:" + reelId, "REEL_REPORT", reason, details, null, Instant.now()));
        return Map.of("status", "REPORTED");
    }

    @Transactional
    public ReelCommentDto addComment(UUID reelId, CreateCommentRequest req) {
        ReelEntity reel = findReel(reelId);
        String author = req.authorName() != null && !req.authorName().isBlank() ? req.authorName().trim() : "Cricket Fan";
        ReelCommentEntity comment = new ReelCommentEntity(
                UUID.randomUUID(),
                reelId,
                author,
                req.body().trim(),
                Instant.now()
        );
        commentRepository.save(comment);
        reel.setCommentsCount(reel.getCommentsCount() + 1);
        reelRepository.save(reel);
        return new ReelCommentDto(comment.getId(), comment.getReelId(), comment.getAuthorName(), comment.getBody(), comment.getCreatedAt());
    }

    @Transactional
    public CreatorProfileDto toggleFollowCreator(String handle, String ignoredClientId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String normalizedHandle = handle.trim();
        List<ReelEntity> creatorReels = reelRepository.findByCreatorHandleIgnoreCaseOrderByCreatedAtDesc(normalizedHandle);
        if (creatorReels.isEmpty()) {
            throw new ResourceNotFoundException("Creator not found: " + handle);
        }
        String canonicalHandle = creatorReels.get(0).getCreatorHandle();
        var existingFollow = creatorFollowRepository.findByUserIdAndCreatorHandle(userId, canonicalHandle);
        boolean nextFollow = existingFollow.isEmpty();
        if (nextFollow) {
            creatorFollowRepository.save(new CreatorFollowEntity(UUID.randomUUID(), userId, canonicalHandle, Instant.now()));
        } else {
            creatorFollowRepository.deleteByUserIdAndCreatorHandle(userId, canonicalHandle);
        }
        return buildCreatorProfile(creatorReels);
    }

    @Transactional(readOnly = true)
    public CreatorProfileDto getCreatorProfile(String handle, String ignoredClientId) {
        List<ReelEntity> creatorReels = reelRepository.findByCreatorHandleIgnoreCaseOrderByCreatedAtDesc(handle.trim());
        if (creatorReels.isEmpty()) {
            throw new ResourceNotFoundException("Creator not found: " + handle);
        }
        return buildCreatorProfile(creatorReels);
    }

    private CreatorProfileDto buildCreatorProfile(List<ReelEntity> reels) {
        ReelEntity head = reels.get(0);
        Optional<UUID> userOpt = CurrentUserContext.currentUserId();
        Map<UUID, ReelUserStateEntity> states = userOpt
                .map(uid -> userStateRepository.findByOwnerUserId(uid).stream()
                        .collect(Collectors.toMap(ReelUserStateEntity::getReelId, s -> s, (a, b) -> a)))
                .orElse(Map.of());
        boolean isFollowing = userOpt
                .map(uid -> creatorFollowRepository.findByUserIdAndCreatorHandle(uid, head.getCreatorHandle()).isPresent())
                .orElse(false);
        List<ReelDto> dtos = reels.stream().map(r -> toDto(r, states.get(r.getId()))).toList();
        return new CreatorProfileDto(
                head.getCreatorName(),
                head.getCreatorHandle(),
                head.getCreatorInitials(),
                head.getCreatorBio(),
                head.getCreatorFollowers(),
                isFollowing,
                dtos
        );
    }

    private ReelEntity findReel(UUID id) {
        return reelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Reel not found: " + id));
    }

    private ReelUserStateEntity getOrCreateStateForUser(UUID reelId, UUID userId) {
        return userStateRepository.findByReelIdAndOwnerUserId(reelId, userId)
                .orElseGet(() -> {
                    ReelUserStateEntity entity = new ReelUserStateEntity(
                            UUID.randomUUID(), reelId, "user-" + userId, false, false, Instant.now());
                    entity.setOwnerUserId(userId);
                    return entity;
                });
    }

    private static String normalizeClient(String clientId) {
        return clientId != null && !clientId.isBlank() ? clientId.trim() : "default-client";
    }

    private static String abbreviate(String name) {
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return name.substring(0, Math.min(2, name.length())).toUpperCase(Locale.ROOT);
        }
        return ("" + Character.toUpperCase(parts[0].charAt(0)) + Character.toUpperCase(parts[1].charAt(0)));
    }

    private static ReelDto toDto(ReelEntity r, ReelUserStateEntity s) {
        return new ReelDto(
                r.getId(),
                r.getCreatorName(),
                r.getCreatorHandle(),
                r.getCreatorInitials(),
                r.getTitle(),
                r.getCaption(),
                r.getMatchTag(),
                r.getCategory(),
                r.getDurationSeconds(),
                r.getThumbnailKey(),
                r.getLikesCount(),
                r.getCommentsCount(),
                r.getSharesCount(),
                r.getViewsCount(),
                s != null && s.isLiked(),
                s != null && s.isSaved(),
                r.isFollowingCreator(),
                r.getCreatedAt()
        );
    }

    public record ReelDto(
            UUID id,
            String creatorName,
            String creatorHandle,
            String creatorInitials,
            String title,
            String caption,
            String matchTag,
            String category,
            int durationSeconds,
            String thumbnailKey,
            int likesCount,
            int commentsCount,
            int sharesCount,
            int viewsCount,
            boolean liked,
            boolean saved,
            boolean followingCreator,
            Instant createdAt
    ) {
    }

    public record ReelCommentDto(
            UUID id,
            UUID reelId,
            String authorName,
            String body,
            Instant createdAt
    ) {
    }

    public record CreatorProfileDto(
            String name,
            String handle,
            String initials,
            String bio,
            int followersCount,
            boolean following,
            List<ReelDto> reels
    ) {
    }

    public record CreateReelRequest(
            @jakarta.validation.constraints.NotBlank @Size(max = 160) String title,
            @jakarta.validation.constraints.NotBlank @Size(max = 500) String caption,
            @Size(max = 120) String matchTag,
            @Size(max = 120) String category,
            @Size(max = 120) String creatorName,
            @Size(max = 120) String creatorHandle,
            Integer durationSeconds,
            @Size(max = 120) String thumbnailKey
    ) {
    }

    public record CreateCommentRequest(
            @Size(max = 80) String authorName,
            @jakarta.validation.constraints.NotBlank @Size(max = 1000) String body
    ) {
    }

    public record ReportReelRequest(
            @NotBlank @Size(max = 120) String reason,
            @Size(max = 1000) String details
    ) {
    }
}
