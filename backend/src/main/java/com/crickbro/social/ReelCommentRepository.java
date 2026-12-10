package com.crickbro.social;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReelCommentRepository extends JpaRepository<ReelCommentEntity, UUID> {
    List<ReelCommentEntity> findByReelIdOrderByCreatedAtDesc(UUID reelId);

    Page<ReelCommentEntity> findByReelIdOrderByCreatedAtDesc(UUID reelId, Pageable pageable);
}
