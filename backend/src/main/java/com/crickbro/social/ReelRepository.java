package com.crickbro.social;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ReelRepository extends JpaRepository<ReelEntity, UUID> {
    List<ReelEntity> findAllByOrderByCreatedAtDesc();

    @Query("""
            SELECT r FROM ReelEntity r
            WHERE (:followingOnly = false OR r.followingCreator = true)
              AND (:category = '' OR UPPER(r.category) = :category)
              AND (:q = '' OR LOWER(r.title) LIKE CONCAT('%', :q, '%')
                         OR LOWER(r.caption) LIKE CONCAT('%', :q, '%')
                         OR LOWER(r.creatorName) LIKE CONCAT('%', :q, '%')
                         OR LOWER(r.matchTag) LIKE CONCAT('%', :q, '%'))
            """)
    Page<ReelEntity> findFilteredReels(
            @Param("followingOnly") boolean followingOnly,
            @Param("category") String category,
            @Param("q") String q,
            Pageable pageable
    );

    List<ReelEntity> findByCreatorHandleIgnoreCaseOrderByCreatedAtDesc(String creatorHandle);
}
