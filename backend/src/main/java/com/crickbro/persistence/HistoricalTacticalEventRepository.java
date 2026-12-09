package com.crickbro.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface HistoricalTacticalEventRepository extends JpaRepository<HistoricalTacticalEventEntity, UUID> {

    List<HistoricalTacticalEventEntity> findByMatchIdOrderByInningsNumberAscOverNumberAsc(UUID matchId);

    List<HistoricalTacticalEventEntity> findByMatchIdIn(Collection<UUID> matchIds);

    List<HistoricalTacticalEventEntity> findByFormatAndInningsNumberOrderByOverNumberAsc(String format, int inningsNumber);

    List<HistoricalTacticalEventEntity> findByFormatOrderByMatchDateDesc(String format);

    void deleteByMatchId(UUID matchId);
}
