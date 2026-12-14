package com.crickbro.engagement;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface UserNotificationRepository extends JpaRepository<UserNotificationEntity, UUID> {
    Page<UserNotificationEntity> findByOwnerUserIdOrderByCreatedAtDesc(UUID ownerUserId, Pageable pageable);

    @Modifying
    @Query("UPDATE UserNotificationEntity n SET n.isRead = true WHERE n.ownerUserId = :ownerUserId AND n.isRead = false")
    int markAllReadByOwnerUserId(@Param("ownerUserId") UUID ownerUserId);
}
