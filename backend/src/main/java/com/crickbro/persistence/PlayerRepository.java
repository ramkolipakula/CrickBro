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

    @Query(
            value = """
                    SELECT DISTINCT p FROM PlayerEntity p
                    LEFT JOIN PlayerAliasEntity a ON a.playerId = p.id
                    WHERE p.normalizedName LIKE CONCAT('%', :q, '%')
                       OR LOWER(p.displayName) LIKE CONCAT('%', :q, '%')
                       OR a.normalizedAlias LIKE CONCAT('%', :q, '%')
                       OR (:surname <> '' AND (
                            p.normalizedName LIKE CONCAT(:firstInitial, '% ', :surname)
                         OR a.normalizedAlias LIKE CONCAT(:firstInitial, '% ', :surname)
                       ))
                    ORDER BY p.displayName ASC
                    """,
            countQuery = """
                    SELECT COUNT(DISTINCT p.id) FROM PlayerEntity p
                    LEFT JOIN PlayerAliasEntity a ON a.playerId = p.id
                    WHERE p.normalizedName LIKE CONCAT('%', :q, '%')
                       OR LOWER(p.displayName) LIKE CONCAT('%', :q, '%')
                       OR a.normalizedAlias LIKE CONCAT('%', :q, '%')
                       OR (:surname <> '' AND (
                            p.normalizedName LIKE CONCAT(:firstInitial, '% ', :surname)
                         OR a.normalizedAlias LIKE CONCAT(:firstInitial, '% ', :surname)
                       ))
                    """
    )
    Page<PlayerEntity> searchByNameOrAliasPaged(
            @Param("q") String normalizedQuery,
            @Param("firstInitial") String firstInitial,
            @Param("surname") String surname,
            Pageable pageable
    );
}
