package com.crickbro.social;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreatorFollowRepository extends JpaRepository<CreatorFollowEntity, UUID> {

    List<CreatorFollowEntity> findByUserId(UUID userId);

    Optional<CreatorFollowEntity> findByUserIdAndCreatorHandle(UUID userId, String creatorHandle);

    void deleteByUserIdAndCreatorHandle(UUID userId, String creatorHandle);
}
