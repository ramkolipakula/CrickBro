package com.crickbro.social;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReelUserStateRepository extends JpaRepository<ReelUserStateEntity, UUID> {
    Optional<ReelUserStateEntity> findByReelIdAndClientId(UUID reelId, String clientId);
    List<ReelUserStateEntity> findByClientId(String clientId);

    Optional<ReelUserStateEntity> findByReelIdAndOwnerUserId(UUID reelId, UUID ownerUserId);
    List<ReelUserStateEntity> findByOwnerUserId(UUID ownerUserId);
}
