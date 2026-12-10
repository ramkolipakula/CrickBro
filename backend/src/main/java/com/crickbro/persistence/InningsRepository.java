package com.crickbro.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InningsRepository extends JpaRepository<InningsEntity, UUID> {
    List<InningsEntity> findByMatchIdOrderByInningsNumberAsc(UUID matchId);

    List<InningsEntity> findByMatchIdInOrderByMatchIdAscInningsNumberAsc(Collection<UUID> matchIds);

    Optional<InningsEntity> findByMatchIdAndInningsNumber(UUID matchId, int inningsNumber);
}
