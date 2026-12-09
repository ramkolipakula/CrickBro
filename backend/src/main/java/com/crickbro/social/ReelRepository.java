package com.crickbro.social;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReelRepository extends JpaRepository<ReelEntity, UUID> {
    List<ReelEntity> findAllByOrderByCreatedAtDesc();
    List<ReelEntity> findByCreatorHandleIgnoreCaseOrderByCreatedAtDesc(String creatorHandle);
}
