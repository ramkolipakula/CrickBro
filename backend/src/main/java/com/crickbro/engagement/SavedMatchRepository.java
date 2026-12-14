package com.crickbro.engagement;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SavedMatchRepository extends JpaRepository<SavedMatchEntity, UUID> {
    Page<SavedMatchEntity> findByOwnerUserIdOrderByCreatedAtDesc(UUID ownerUserId, Pageable pageable);
    Optional<SavedMatchEntity> findByOwnerUserIdAndMatchIdAndMatchSourceIgnoreCase(UUID ownerUserId, String matchId, String matchSource);
    long deleteByOwnerUserIdAndMatchIdAndMatchSourceIgnoreCase(UUID ownerUserId, String matchId, String matchSource);
    long deleteByOwnerUserIdAndMatchId(UUID ownerUserId, String matchId);
}
