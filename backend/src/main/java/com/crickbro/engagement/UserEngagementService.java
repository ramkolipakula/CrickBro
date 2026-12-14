package com.crickbro.engagement;

import com.crickbro.persistence.MatchEntity;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.MatchService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class UserEngagementService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_MATCH_SOURCES = Set.of("LOCAL", "LIVE", "HISTORICAL");

    private final SavedMatchRepository savedMatchRepo;
    private final SavedPlayerRepository savedPlayerRepo;
    private final UserNotificationRepository notificationRepo;
    private final MatchService matchService;

    public UserEngagementService(
            SavedMatchRepository savedMatchRepo,
            SavedPlayerRepository savedPlayerRepo,
            UserNotificationRepository notificationRepo,
            MatchService matchService
    ) {
        this.savedMatchRepo = savedMatchRepo;
        this.savedPlayerRepo = savedPlayerRepo;
        this.notificationRepo = notificationRepo;
        this.matchService = matchService;
    }

    @Transactional(readOnly = true)
    public Page<SavedMatchDto> listSavedMatches(int page, int size) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        return savedMatchRepo.findByOwnerUserIdOrderByCreatedAtDesc(userId, boundedPage(page, size))
                .map(UserEngagementService::toDto);
    }

    @Transactional
    public SavedMatchDto saveMatch(SaveMatchRequest req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String matchId = req.matchId().trim();
        String source = req.matchSource().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_MATCH_SOURCES.contains(source)) {
            throw new IllegalArgumentException("matchSource must be one of LOCAL, LIVE, HISTORICAL");
        }

        String resolvedTitle = req.title() != null && !req.title().isBlank() ? req.title().trim() : null;
        if ("LOCAL".equals(source) || "HISTORICAL".equals(source)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(matchId);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid matchId UUID for source " + source);
            }
            MatchEntity match = matchService.findMatchOrThrow(uuid);
            matchService.assertCanReadMatch(match);
            if (resolvedTitle == null) {
                resolvedTitle = match.getTeamA() + " vs " + match.getTeamB();
            }
        }

        var existing = savedMatchRepo.findByOwnerUserIdAndMatchIdAndMatchSourceIgnoreCase(userId, matchId, source);
        if (existing.isPresent()) {
            return toDto(existing.get());
        }

        SavedMatchEntity entity = new SavedMatchEntity(
                UUID.randomUUID(), userId, matchId, source, resolvedTitle, Instant.now());
        return toDto(savedMatchRepo.save(entity));
    }

    @Transactional
    public void removeSavedMatch(String matchId, String matchSource) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String cleanId = matchId == null ? "" : matchId.trim();
        if (cleanId.isEmpty()) {
            throw new IllegalArgumentException("matchId must not be blank");
        }
        if (matchSource != null && !matchSource.isBlank()) {
            savedMatchRepo.deleteByOwnerUserIdAndMatchIdAndMatchSourceIgnoreCase(
                    userId, cleanId, matchSource.trim().toUpperCase(Locale.ROOT));
        } else {
            savedMatchRepo.deleteByOwnerUserIdAndMatchId(userId, cleanId);
        }
    }

    @Transactional(readOnly = true)
    public Page<SavedPlayerDto> listSavedPlayers(int page, int size) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        return savedPlayerRepo.findByOwnerUserIdOrderByCreatedAtDesc(userId, boundedPage(page, size))
                .map(UserEngagementService::toDto);
    }

    @Transactional
    public SavedPlayerDto savePlayer(SavePlayerRequest req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String cleanName = req.playerName().trim();
        var existing = savedPlayerRepo.findByOwnerUserIdAndPlayerNameIgnoreCase(userId, cleanName);
        if (existing.isPresent()) {
            return toDto(existing.get());
        }
        SavedPlayerEntity entity = new SavedPlayerEntity(UUID.randomUUID(), userId, cleanName, Instant.now());
        return toDto(savedPlayerRepo.save(entity));
    }

    @Transactional
    public void removeSavedPlayer(String playerName) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String cleanName = playerName == null ? "" : playerName.trim();
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("playerName must not be blank");
        }
        savedPlayerRepo.deleteByOwnerUserIdAndPlayerNameIgnoreCase(userId, cleanName);
    }

    @Transactional(readOnly = true)
    public Page<UserNotificationDto> listNotifications(int page, int size) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        return notificationRepo.findByOwnerUserIdOrderByCreatedAtDesc(userId, boundedPage(page, size))
                .map(UserEngagementService::toDto);
    }

    @Transactional
    public MarkReadResultDto markAllNotificationsRead() {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        int updated = notificationRepo.markAllReadByOwnerUserId(userId);
        return new MarkReadResultDto(updated);
    }

    private static PageRequest boundedPage(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize);
    }

    private static SavedMatchDto toDto(SavedMatchEntity e) {
        return new SavedMatchDto(e.getId(), e.getMatchId(), e.getMatchSource(), e.getTitle(), e.getCreatedAt());
    }

    private static SavedPlayerDto toDto(SavedPlayerEntity e) {
        return new SavedPlayerDto(e.getId(), e.getPlayerName(), e.getCreatedAt());
    }

    private static UserNotificationDto toDto(UserNotificationEntity e) {
        return new UserNotificationDto(
                e.getId(), e.getTitle(), e.getBody(), e.getCategory(), e.getMatchId(), e.isRead(), e.getCreatedAt());
    }

    public record SaveMatchRequest(
            @NotBlank @Size(max = 120) String matchId,
            @NotBlank @Size(max = 32) String matchSource,
            @Size(max = 200) String title
    ) {
    }

    public record SavePlayerRequest(
            @NotBlank @Size(max = 160) String playerName
    ) {
    }

    public record SavedMatchDto(
            UUID id,
            String matchId,
            String matchSource,
            String title,
            Instant createdAt
    ) {
    }

    public record SavedPlayerDto(
            UUID id,
            String playerName,
            Instant createdAt
    ) {
    }

    public record UserNotificationDto(
            UUID id,
            String title,
            String body,
            String category,
            String matchId,
            boolean read,
            Instant createdAt
    ) {
    }

    public record MarkReadResultDto(int updatedCount) {
    }
}
