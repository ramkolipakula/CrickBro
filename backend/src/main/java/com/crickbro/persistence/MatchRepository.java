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
            WHERE m.visibility = 'PUBLIC'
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
            WHERE (m.visibility = 'PUBLIC' OR (:hasUserId = true AND m.createdByUserId = :userId))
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
            WHERE (m.visibility = 'PUBLIC' OR (:hasUserId = true AND m.createdByUserId = :userId))
              AND (LOWER(m.teamA) LIKE CONCAT('%', :team, '%')
                OR LOWER(m.teamB) LIKE CONCAT('%', :team, '%'))
            ORDER BY m.createdAt DESC
            """)
    List<MatchEntity> findVisibleByTeamKeywordOrderByCreatedAtDesc(
            @Param("team") String team,
            @Param("hasUserId") boolean hasUserId,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE LOWER(m.teamA) LIKE CONCAT('%', :q, '%')
               OR LOWER(m.teamB) LIKE CONCAT('%', :q, '%')
               OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :q, '%')
            ORDER BY m.createdAt DESC
            """)
    List<MatchEntity> searchMatchesByKeyword(@Param("q") String q, Pageable pageable);

    Optional<MatchEntity> findFirstByPayloadSha256AndCanonicalArchiveTrue(String payloadSha256);

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.source = :source
              AND m.canonicalArchive = true
              AND m.externalMatchId IS NOT NULL
              AND LOWER(TRIM(m.externalMatchId)) = LOWER(TRIM(:externalMatchId))
            """)
    Optional<MatchEntity> findFirstBySourceAndExternalMatchIdAndCanonicalArchiveTrue(
            @Param("source") String source,
            @Param("externalMatchId") String externalMatchId
    );

    Optional<MatchEntity> findFirstBySourceAndCanonicalMatchKeyAndCanonicalArchiveTrue(
            String source,
            String canonicalMatchKey
    );

    Optional<MatchEntity> findFirstBySourceAndCricsheetMatchIdAndCanonicalArchiveTrue(
            String source,
            String cricsheetMatchId
    );

    List<MatchEntity> findBySourceAndPayloadSha256InAndCanonicalArchiveTrue(
            String source,
            java.util.Collection<String> payloadSha256s
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.source = :source
              AND m.canonicalArchive = true
              AND m.matchDate = :matchDate
              AND m.format = :format
              AND LOWER(TRIM(COALESCE(m.matchNumber, ''))) = :matchNumberLower
              AND (
                    (LOWER(TRIM(m.teamA)) = :team1Lower AND LOWER(TRIM(m.teamB)) = :team2Lower)
                 OR (LOWER(TRIM(m.teamA)) = :team2Lower AND LOWER(TRIM(m.teamB)) = :team1Lower)
              )
            """)
    List<MatchEntity> findCanonicalByNaturalMatchKey(
            @Param("source") String source,
            @Param("matchDate") java.time.LocalDate matchDate,
            @Param("format") MatchFormat format,
            @Param("team1Lower") String team1Lower,
            @Param("team2Lower") String team2Lower,
            @Param("matchNumberLower") String matchNumberLower
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.source = :source
              AND m.canonicalArchive = true
              AND m.externalMatchId LIKE CONCAT(:prefix, '%')
            """)
    List<MatchEntity> findCanonicalByExternalIdPrefix(
            @Param("source") String source,
            @Param("prefix") String prefix
    );

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.source = :source
              AND m.canonicalArchive = true
              AND m.matchDate = :matchDate
              AND m.format = :format
              AND LOWER(TRIM(COALESCE(m.competition, ''))) = :competitionLower
              AND LOWER(TRIM(COALESCE(m.season, ''))) = :seasonLower
              AND LOWER(TRIM(m.battingFirstTeam)) = :battingFirstLower
              AND (
                    (LOWER(TRIM(m.teamA)) = :team1Lower AND LOWER(TRIM(m.teamB)) = :team2Lower)
                 OR (LOWER(TRIM(m.teamA)) = :team2Lower AND LOWER(TRIM(m.teamB)) = :team1Lower)
              )
            """)
    List<MatchEntity> findCanonicalByNaturalMatchKeyWithoutNumber(
            @Param("source") String source,
            @Param("matchDate") java.time.LocalDate matchDate,
            @Param("format") MatchFormat format,
            @Param("team1Lower") String team1Lower,
            @Param("team2Lower") String team2Lower,
            @Param("competitionLower") String competitionLower,
            @Param("seasonLower") String seasonLower,
            @Param("battingFirstLower") String battingFirstLower
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MatchEntity m WHERE m.id = :id")
    Optional<MatchEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
            ORDER BY m.matchDate DESC NULLS LAST, m.createdAt DESC
            """)
    Page<MatchEntity> findCanonicalPublicArchiveMatches(Pageable pageable);

    @Query("""
            SELECT m FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
              AND m.format = :format
            ORDER BY m.matchDate DESC NULLS LAST, m.createdAt DESC
            """)
    Page<MatchEntity> findCanonicalPublicArchiveMatchesByFormat(
            @Param("format") MatchFormat format,
            Pageable pageable
    );

    @Query("""
            SELECT COUNT(m) FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
              AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
            """)
    long countCanonicalNonManual();

    @Query("""
            SELECT COUNT(m), MIN(m.matchDate), MAX(m.matchDate)
            FROM MatchEntity m
            WHERE m.canonicalArchive = true
              AND m.visibility = 'PUBLIC'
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
              AND m.visibility = 'PUBLIC'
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
            WHERE m.visibility = 'PUBLIC'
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
            WHERE m.visibility = 'PUBLIC'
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
            WHERE m.visibility = 'PUBLIC'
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

    @Query(
            value = """
                    SELECT m.* FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                      AND (:hasQuery = FALSE OR (
                            LOWER(m.team_a) LIKE CONCAT('%', :queryLower, '%')
                         OR LOWER(m.team_b) LIKE CONCAT('%', :queryLower, '%')
                         OR LOWER(COALESCE(m.venue, '')) LIKE CONCAT('%', :queryLower, '%')
                         OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :queryLower, '%')
                      ))
                      AND (:hasFormat = FALSE OR UPPER(m.format) = :format)
                      AND (:hasTeam = FALSE OR LOWER(TRIM(m.team_a)) = :teamLower OR LOWER(TRIM(m.team_b)) = :teamLower)
                      AND (:hasVenue = FALSE OR LOWER(TRIM(COALESCE(m.venue, ''))) = :venueLower)
                      AND (:hasCompetition = FALSE OR LOWER(TRIM(COALESCE(m.competition, ''))) = :competitionLower)
                      AND (:hasSeason = FALSE OR LOWER(TRIM(COALESCE(m.season, ''))) = :seasonLower)
                      AND (:hasFromDate = FALSE OR (m.match_date IS NOT NULL AND m.match_date >= :fromDate))
                      AND (:hasToDate = FALSE OR (m.match_date IS NOT NULL AND m.match_date <= :toDate))
                      AND (:hasOutcomeType = FALSE OR UPPER(m.outcome_type) = :outcomeType)
                      AND (:superOverOnly = FALSE OR EXISTS (
                            SELECT 1 FROM innings i WHERE i.match_id = m.id AND i.is_super_over = TRUE
                      ))
                    ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC, m.id DESC
                    """,
            countQuery = """
                    SELECT COUNT(*) FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                      AND (:hasQuery = FALSE OR (
                            LOWER(m.team_a) LIKE CONCAT('%', :queryLower, '%')
                         OR LOWER(m.team_b) LIKE CONCAT('%', :queryLower, '%')
                         OR LOWER(COALESCE(m.venue, '')) LIKE CONCAT('%', :queryLower, '%')
                         OR LOWER(COALESCE(m.competition, '')) LIKE CONCAT('%', :queryLower, '%')
                      ))
                      AND (:hasFormat = FALSE OR UPPER(m.format) = :format)
                      AND (:hasTeam = FALSE OR LOWER(TRIM(m.team_a)) = :teamLower OR LOWER(TRIM(m.team_b)) = :teamLower)
                      AND (:hasVenue = FALSE OR LOWER(TRIM(COALESCE(m.venue, ''))) = :venueLower)
                      AND (:hasCompetition = FALSE OR LOWER(TRIM(COALESCE(m.competition, ''))) = :competitionLower)
                      AND (:hasSeason = FALSE OR LOWER(TRIM(COALESCE(m.season, ''))) = :seasonLower)
                      AND (:hasFromDate = FALSE OR (m.match_date IS NOT NULL AND m.match_date >= :fromDate))
                      AND (:hasToDate = FALSE OR (m.match_date IS NOT NULL AND m.match_date <= :toDate))
                      AND (:hasOutcomeType = FALSE OR UPPER(m.outcome_type) = :outcomeType)
                      AND (:superOverOnly = FALSE OR EXISTS (
                            SELECT 1 FROM innings i WHERE i.match_id = m.id AND i.is_super_over = TRUE
                      ))
                    """,
            nativeQuery = true
    )
    Page<MatchEntity> findHistoricalPublicMatches(
            @Param("hasQuery") boolean hasQuery,
            @Param("queryLower") String queryLower,
            @Param("hasFormat") boolean hasFormat,
            @Param("format") String format,
            @Param("hasTeam") boolean hasTeam,
            @Param("teamLower") String teamLower,
            @Param("hasVenue") boolean hasVenue,
            @Param("venueLower") String venueLower,
            @Param("hasCompetition") boolean hasCompetition,
            @Param("competitionLower") String competitionLower,
            @Param("hasSeason") boolean hasSeason,
            @Param("seasonLower") String seasonLower,
            @Param("hasFromDate") boolean hasFromDate,
            @Param("fromDate") LocalDate fromDate,
            @Param("hasToDate") boolean hasToDate,
            @Param("toDate") LocalDate toDate,
            @Param("hasOutcomeType") boolean hasOutcomeType,
            @Param("outcomeType") String outcomeType,
            @Param("superOverOnly") boolean superOverOnly,
            Pageable pageable
    );

    @Query(
            value = """
                    SELECT COUNT(*), MIN(m.match_date), MAX(m.match_date)
                    FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                    """,
            nativeQuery = true
    )
    List<Object[]> summarizeCanonicalPublicFacetStats();

    @Query(
            value = """
                    SELECT DISTINCT m.format
                    FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                      AND m.format IS NOT NULL
                    ORDER BY m.format ASC
                    """,
            nativeQuery = true
    )
    List<String> findDistinctCanonicalPublicFormats();

    @Query(
            value = """
                    SELECT DISTINCT TRIM(m.competition)
                    FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                      AND m.competition IS NOT NULL
                      AND TRIM(m.competition) <> ''
                    ORDER BY TRIM(m.competition) ASC
                    LIMIT 500
                    """,
            nativeQuery = true
    )
    List<String> findDistinctCanonicalPublicCompetitions();

    @Query(
            value = """
                    SELECT DISTINCT TRIM(m.season)
                    FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                      AND m.season IS NOT NULL
                      AND TRIM(m.season) <> ''
                    ORDER BY TRIM(m.season) DESC
                    LIMIT 200
                    """,
            nativeQuery = true
    )
    List<String> findDistinctCanonicalPublicSeasons();

    @Query(
            value = """
                    SELECT DISTINCT TRIM(m.venue)
                    FROM matches m
                    WHERE m.canonical_archive = TRUE
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND m.visibility = 'PUBLIC'
                      AND m.venue IS NOT NULL
                      AND TRIM(m.venue) <> ''
                    ORDER BY TRIM(m.venue) ASC
                    LIMIT 500
                    """,
            nativeQuery = true
    )
    List<String> findDistinctCanonicalPublicVenues();

    @Query(
            value = """
                    SELECT DISTINCT team_name FROM (
                        SELECT TRIM(m.team_a) AS team_name
                        FROM matches m
                        WHERE m.canonical_archive = TRUE
                          AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                          AND m.visibility = 'PUBLIC'
                        UNION
                        SELECT TRIM(m.team_b) AS team_name
                        FROM matches m
                        WHERE m.canonical_archive = TRUE
                          AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                          AND m.visibility = 'PUBLIC'
                    ) t
                    WHERE team_name IS NOT NULL AND team_name <> ''
                    ORDER BY team_name ASC
                    LIMIT 500
                    """,
            nativeQuery = true
    )
    List<String> findDistinctCanonicalPublicTeams();
}
