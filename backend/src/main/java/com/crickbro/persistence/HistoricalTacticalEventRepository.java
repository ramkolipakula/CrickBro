package com.crickbro.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface HistoricalTacticalEventRepository extends JpaRepository<HistoricalTacticalEventEntity, UUID> {

    List<HistoricalTacticalEventEntity> findByMatchIdOrderByInningsNumberAscOverNumberAsc(UUID matchId);

    List<HistoricalTacticalEventEntity> findByMatchIdIn(Collection<UUID> matchIds);

    List<HistoricalTacticalEventEntity> findByFormatAndInningsNumberOrderByOverNumberAsc(String format, int inningsNumber);

    List<HistoricalTacticalEventEntity> findByFormatOrderByMatchDateDesc(String format);

    @Query("""
            SELECT e FROM HistoricalTacticalEventEntity e
            JOIN MatchEntity m ON m.id = e.matchId
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND e.format = :format
              AND e.matchPhase = :matchPhase
            ORDER BY e.matchDate DESC NULLS LAST, e.overNumber ASC
            """)
    List<HistoricalTacticalEventEntity> findCanonicalPublicByFormatAndMatchPhase(
            @Param("format") String format,
            @Param("matchPhase") String matchPhase,
            Pageable pageable
    );

    @Query("""
            SELECT e FROM HistoricalTacticalEventEntity e
            JOIN MatchEntity m ON m.id = e.matchId
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (:hasExcludeMatchId = false OR m.id <> :excludeMatchId)
              AND (:hasFormat = false OR UPPER(e.format) = :format)
              AND (:hasCompetition = false OR LOWER(COALESCE(e.competition, '')) LIKE CONCAT('%', :competition, '%'))
              AND (:hasSeason = false OR LOWER(COALESCE(e.season, '')) = :season)
            ORDER BY e.matchDate DESC NULLS LAST, e.overNumber ASC
            """)
    List<HistoricalTacticalEventEntity> searchCanonicalCandidates(
            @Param("hasExcludeMatchId") boolean hasExcludeMatchId,
            @Param("excludeMatchId") UUID excludeMatchId,
            @Param("hasFormat") boolean hasFormat,
            @Param("format") String format,
            @Param("hasCompetition") boolean hasCompetition,
            @Param("competition") String competition,
            @Param("hasSeason") boolean hasSeason,
            @Param("season") String season,
            Pageable pageable
    );

    void deleteByMatchId(UUID matchId);
}
