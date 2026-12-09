package com.crickbro.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MatchRepository extends JpaRepository<MatchEntity, UUID> {

    List<MatchEntity> findAllByOrderByCreatedAtDesc();

    List<MatchEntity> findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();

    Optional<MatchEntity> findFirstByPayloadSha256AndCanonicalArchiveTrue(String payloadSha256);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MatchEntity m WHERE m.id = :id")
    Optional<MatchEntity> findByIdForUpdate(@Param("id") UUID id);
}
