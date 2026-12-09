package com.crickbro.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PlayerMatchupStatRepository extends JpaRepository<PlayerMatchupStatEntity, UUID> {

    List<PlayerMatchupStatEntity> findByMatchId(UUID matchId);

    List<PlayerMatchupStatEntity> findByMatchIdIn(Collection<UUID> matchIds);

    void deleteByMatchId(UUID matchId);
}
