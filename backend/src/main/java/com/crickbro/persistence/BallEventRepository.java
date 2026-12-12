package com.crickbro.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BallEventRepository extends JpaRepository<BallEventEntity, UUID> {

    List<BallEventEntity> findByMatchIdOrderByInningsNumberAscEventSequenceAsc(UUID matchId);

    Page<BallEventEntity> findByMatchIdOrderByInningsNumberAscEventSequenceAsc(UUID matchId, Pageable pageable);

    List<BallEventEntity> findByMatchIdInOrderByMatchIdAscInningsNumberAscEventSequenceAsc(Collection<UUID> matchIds);

    List<BallEventEntity> findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc();

    Optional<BallEventEntity> findByMatchIdAndIdempotencyKey(UUID matchId, String idempotencyKey);

    @Query("""
            SELECT b FROM BallEventEntity b
            JOIN MatchEntity m ON b.matchId = m.id
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (
                b.batterPlayerId IN :playerIds
                OR b.bowlerPlayerId IN :playerIds
                OR b.dismissedPlayerId IN :playerIds
                OR LOWER(b.batter) IN :exactLowerNames
                OR LOWER(b.bowler) IN :exactLowerNames
                OR LOWER(COALESCE(b.dismissedBatter, '')) IN :exactLowerNames
                OR (:substringTerm <> '' AND (
                      LOWER(b.batter) LIKE CONCAT('%', :substringTerm, '%')
                   OR LOWER(b.bowler) LIKE CONCAT('%', :substringTerm, '%')
                   OR LOWER(COALESCE(b.dismissedBatter, '')) LIKE CONCAT('%', :substringTerm, '%')
                ))
              )
            ORDER BY b.matchId ASC, b.inningsNumber ASC, b.eventSequence ASC
            """)
    List<BallEventEntity> findCanonicalDeliveriesForPlayer(
            @Param("playerIds") Collection<UUID> playerIds,
            @Param("exactLowerNames") Collection<String> exactLowerNames,
            @Param("substringTerm") String substringTerm
    );

    @Query("""
            SELECT b FROM BallEventEntity b
            JOIN MatchEntity m ON b.matchId = m.id
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (
                LOWER(b.batter) IN :exactLowerNames
                OR LOWER(b.bowler) IN :exactLowerNames
                OR LOWER(COALESCE(b.dismissedBatter, '')) IN :exactLowerNames
                OR (:substringTerm <> '' AND (
                      LOWER(b.batter) LIKE CONCAT('%', :substringTerm, '%')
                   OR LOWER(b.bowler) LIKE CONCAT('%', :substringTerm, '%')
                   OR LOWER(COALESCE(b.dismissedBatter, '')) LIKE CONCAT('%', :substringTerm, '%')
                ))
              )
            ORDER BY b.matchId ASC, b.inningsNumber ASC, b.eventSequence ASC
            """)
    List<BallEventEntity> findCanonicalDeliveriesForPlayerNames(
            @Param("exactLowerNames") Collection<String> exactLowerNames,
            @Param("substringTerm") String substringTerm
    );

    void deleteByMatchId(UUID matchId);
}
