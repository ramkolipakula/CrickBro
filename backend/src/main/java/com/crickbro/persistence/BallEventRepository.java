package com.crickbro.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BallEventRepository extends JpaRepository<BallEventEntity, UUID> {

    List<BallEventEntity> findByMatchIdOrderByInningsNumberAscEventSequenceAsc(UUID matchId);

    List<BallEventEntity> findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc();

    Optional<BallEventEntity> findByMatchIdAndIdempotencyKey(UUID matchId, String idempotencyKey);

    void deleteByMatchId(UUID matchId);
}
