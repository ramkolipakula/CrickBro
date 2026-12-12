package com.crickbro.persistence;

import com.crickbro.cricketdata.MatchFormat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PlayerMatchupStatRepository extends JpaRepository<PlayerMatchupStatEntity, UUID> {

    List<PlayerMatchupStatEntity> findByMatchId(UUID matchId);

    List<PlayerMatchupStatEntity> findByMatchIdIn(Collection<UUID> matchIds);

    @Query("""
            SELECT s, m FROM PlayerMatchupStatEntity s
            JOIN MatchEntity m ON m.id = s.matchId
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (:hasFormat = false OR m.format = :format)
              AND (:hasCompetition = false OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :competition, '%'))
              AND (:hasSeason = false OR LOWER(TRIM(COALESCE(m.season, ''))) = :season)
              AND (:hasFromDate = false OR (m.matchDate IS NOT NULL AND m.matchDate >= :fromDate))
              AND (:hasToDate = false OR (m.matchDate IS NOT NULL AND m.matchDate <= :toDate))
              AND (
                (:hasBatterId = true AND s.batterPlayerId = :batterId)
                OR LOWER(s.batterName) IN :batterLowerNames
              )
              AND (
                (:hasBowlerId = true AND s.bowlerPlayerId = :bowlerId)
                OR LOWER(s.bowlerName) IN :bowlerLowerNames
              )
            """)
    List<Object[]> findCanonicalMatchupsFiltered(
            @Param("hasFormat") boolean hasFormat,
            @Param("format") MatchFormat format,
            @Param("hasCompetition") boolean hasCompetition,
            @Param("competition") String competition,
            @Param("hasSeason") boolean hasSeason,
            @Param("season") String season,
            @Param("hasFromDate") boolean hasFromDate,
            @Param("fromDate") LocalDate fromDate,
            @Param("hasToDate") boolean hasToDate,
            @Param("toDate") LocalDate toDate,
            @Param("hasBatterId") boolean hasBatterId,
            @Param("batterId") UUID batterId,
            @Param("batterLowerNames") Collection<String> batterLowerNames,
            @Param("hasBowlerId") boolean hasBowlerId,
            @Param("bowlerId") UUID bowlerId,
            @Param("bowlerLowerNames") Collection<String> bowlerLowerNames
    );

    @Query("""
            SELECT s, m FROM PlayerMatchupStatEntity s
            JOIN MatchEntity m ON m.id = s.matchId
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (s.batterPlayerId IN :batterIds OR LOWER(s.batterName) IN :batterLowerNames)
              AND (s.bowlerPlayerId IN :bowlerIds OR LOWER(s.bowlerName) IN :bowlerLowerNames)
            """)
    List<Object[]> findCanonicalMatchupsForPlayerPool(
            @Param("batterIds") Collection<UUID> batterIds,
            @Param("batterLowerNames") Collection<String> batterLowerNames,
            @Param("bowlerIds") Collection<UUID> bowlerIds,
            @Param("bowlerLowerNames") Collection<String> bowlerLowerNames
    );

    void deleteByMatchId(UUID matchId);
}
