package com.crickbro.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlayerAliasRepository extends JpaRepository<PlayerAliasEntity, UUID> {

    List<PlayerAliasEntity> findByPlayerId(UUID playerId);

    Optional<PlayerAliasEntity> findByPlayerIdAndNormalizedAlias(UUID playerId, String normalizedAlias);

    List<PlayerAliasEntity> findByNormalizedAlias(String normalizedAlias);

    List<PlayerAliasEntity> findByNormalizedAliasContaining(String normalizedAlias);
}
