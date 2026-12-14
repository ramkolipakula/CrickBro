package com.crickbro.engagement;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SavedPlayerRepository extends JpaRepository<SavedPlayerEntity, UUID> {
    Page<SavedPlayerEntity> findByOwnerUserIdOrderByCreatedAtDesc(UUID ownerUserId, Pageable pageable);
    Optional<SavedPlayerEntity> findByOwnerUserIdAndPlayerNameIgnoreCase(UUID ownerUserId, String playerName);
    long deleteByOwnerUserIdAndPlayerNameIgnoreCase(UUID ownerUserId, String playerName);
}
