package com.crickbro.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlayerRepository extends JpaRepository<PlayerEntity, UUID> {

    Optional<PlayerEntity> findByCricsheetPersonId(String cricsheetPersonId);

    List<PlayerEntity> findByNormalizedName(String normalizedName);

    Page<PlayerEntity> findAllByOrderByDisplayNameAsc(Pageable pageable);

    @Query("SELECT p FROM PlayerEntity p WHERE p.normalizedName LIKE CONCAT('%', :q, '%') OR LOWER(p.displayName) LIKE CONCAT('%', :q, '%') ORDER BY p.displayName ASC")
    List<PlayerEntity> searchByName(@Param("q") String normalizedQuery);
}
