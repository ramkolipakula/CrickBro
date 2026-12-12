package com.crickbro.persistence;

import com.crickbro.cricketdata.MatchFormat;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MatchRepository extends JpaRepository<MatchEntity, UUID> {

    List<MatchEntity> findAllByOrderByCreatedAtDesc();

    Page<MatchEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.canonicalArchive = true
               OR m.visibility = 'PUBLIC'
               OR (:hasUserId = true AND m.createdByUserId = :userId)
            ORDER BY m.createdAt DESC
            """)
    Page<MatchEntity> findVisibleMatches(
            @Param("hasUserId") boolean hasUserId,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE (m.canonicalArchive = true OR m.visibility = 'PUBLIC' OR (:hasUserId = true AND m.createdByUserId = :userId))
              AND (LOWER(m.teamA) LIKE CONCAT('%', :q, '%')
                OR LOWER(m.teamB) LIKE CONCAT('%', :q, '%')
                OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :q, '%'))
            ORDER BY m.createdAt DESC
            """)
    List<MatchEntity> searchVisibleMatchesByKeyword(
            @Param("q") String q,
            @Param("hasUserId") boolean hasUserId,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    List<MatchEntity> findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();

    Page<MatchEntity> findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc(Pageable pageable);

    Page<MatchEntity> findByCanonicalArchiveTrueAndFormatOrderByMatchDateDescCreatedAtDesc(MatchFormat format, Pageable pageable);

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE LOWER(m.teamA) LIKE CONCAT('%', :team, '%')
               OR LOWER(m.teamB) LIKE CONCAT('%', :team, '%')
            ORDER BY m.createdAt DESC
            """)
    List<MatchEntity> findByTeamKeywordOrderByCreatedAtDesc(@Param("team") String team, Pageable pageable);

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE LOWER(m.teamA) LIKE CONCAT('%', :q, '%')
               OR LOWER(m.teamB) LIKE CONCAT('%', :q, '%')
               OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :q, '%')
            ORDER BY m.createdAt DESC
            """)
    List<MatchEntity> searchMatchesByKeyword(@Param("q") String q, Pageable pageable);

    Optional<MatchEntity> findFirstByPayloadSha256AndCanonicalArchiveTrue(String payloadSha256);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MatchEntity m WHERE m.id = :id")
    Optional<MatchEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT COUNT(m) FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
            """)
    long countCanonicalNonManual();

    @Query("""
            SELECT COUNT(m), MIN(m.matchDate), MAX(m.matchDate)
            FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (:hasFormat = false OR m.format = :format)
              AND (:hasCompetition = false OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :competition, '%'))
              AND (:hasSeason = false OR LOWER(TRIM(COALESCE(m.season, ''))) = :season)
              AND (:hasFromDate = false OR (m.matchDate IS NOT NULL AND m.matchDate >= :fromDate))
              AND (:hasToDate = false OR (m.matchDate IS NOT NULL AND m.matchDate <= :toDate))
            """)
    List<Object[]> summarizeCanonicalNonManualScope(
            @Param("hasFormat") boolean hasFormat,
            @Param("format") MatchFormat format,
            @Param("hasCompetition") boolean hasCompetition,
            @Param("competition") String competition,
            @Param("hasSeason") boolean hasSeason,
            @Param("season") String season,
            @Param("hasFromDate") boolean hasFromDate,
            @Param("fromDate") LocalDate fromDate,
            @Param("hasToDate") boolean hasToDate,
            @Param("toDate") LocalDate toDate
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND (:hasFormat = false OR m.format = :format)
              AND m.outcomeType IN (com.crickbro.domain.MatchOutcomeType.WIN, com.crickbro.domain.MatchOutcomeType.DRAW)
            ORDER BY m.matchDate DESC NULLS LAST, m.createdAt DESC
            """)
    Page<MatchEntity> findCanonicalDecidedMatches(
            @Param("hasFormat") boolean hasFormat,
            @Param("format") MatchFormat format,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE (m.canonicalArchive = true OR m.visibility = 'PUBLIC')
              AND (:hasExclude = false OR m.id <> :excludeMatchId)
              AND (LOWER(TRIM(m.teamA)) = :teamLower OR LOWER(TRIM(m.teamB)) = :teamLower)
              AND m.outcomeType <> com.crickbro.domain.MatchOutcomeType.IN_PROGRESS
            ORDER BY m.matchDate DESC NULLS LAST, m.createdAt DESC
            """)
    List<MatchEntity> findRecentPublicCompletedByTeam(
            @Param("teamLower") String teamLower,
            @Param("hasExclude") boolean hasExclude,
            @Param("excludeMatchId") UUID excludeMatchId,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE (m.canonicalArchive = true OR m.visibility = 'PUBLIC')
              AND (:hasExclude = false OR m.id <> :excludeMatchId)
              AND ((LOWER(TRIM(m.teamA)) = :teamALower AND LOWER(TRIM(m.teamB)) = :teamBLower)
                OR (LOWER(TRIM(m.teamA)) = :teamBLower AND LOWER(TRIM(m.teamB)) = :teamALower))
              AND m.outcomeType <> com.crickbro.domain.MatchOutcomeType.IN_PROGRESS
            ORDER BY m.matchDate DESC NULLS LAST, m.createdAt DESC
            """)
    List<MatchEntity> findRecentPublicHeadToHead(
            @Param("teamALower") String teamALower,
            @Param("teamBLower") String teamBLower,
            @Param("hasExclude") boolean hasExclude,
            @Param("excludeMatchId") UUID excludeMatchId,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE (m.canonicalArchive = true OR m.visibility = 'PUBLIC')
              AND (:hasExclude = false OR m.id <> :excludeMatchId)
              AND m.venue IS NOT NULL
              AND (LOWER(TRIM(m.venue)) = :venueLower
                OR LOWER(TRIM(m.venue)) = :venuePrimary
                OR LOWER(TRIM(m.venue)) LIKE CONCAT(:venuePrimary, ',%'))
              AND m.outcomeType <> com.crickbro.domain.MatchOutcomeType.IN_PROGRESS
            ORDER BY m.matchDate DESC NULLS LAST, m.createdAt DESC
            """)
    List<MatchEntity> findRecentPublicByVenue(
            @Param("venueLower") String venueLower,
            @Param("venuePrimary") String venuePrimary,
            @Param("hasExclude") boolean hasExclude,
            @Param("excludeMatchId") UUID excludeMatchId,
            Pageable pageable
    );
}
