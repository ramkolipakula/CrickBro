package com.crickbro.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ReplaySessionRepository extends JpaRepository<ReplaySessionEntity, UUID> {
    Optional<ReplaySessionEntity> findTopByMatchIdOrderByCreatedAtDesc(UUID matchId);
}
