package com.crickbro.persistence;

import com.crickbro.cricketdata.MatchFormat;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MatchRepository extends JpaRepository<MatchEntity, UUID> {

    List<MatchEntity> findAllByOrderByCreatedAtDesc();

    Page<MatchEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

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
}
