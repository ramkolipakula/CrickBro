package com.crickbro.ai;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AiConversationRepository extends JpaRepository<AiConversationEntity, UUID> {
    List<AiConversationEntity> findAllByOrderByUpdatedAtDesc();

    Page<AiConversationEntity> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    Page<AiConversationEntity> findByOwnerUserIdOrderByUpdatedAtDesc(UUID ownerUserId, Pageable pageable);
}
