package com.crickbro.service;

import com.crickbro.api.dto.MatchDtos.BallEventSubmissionResponse;
import com.crickbro.api.dto.SubmitBallEventRequest;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchEngine;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.support.JwtTestHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MatchServiceTest {

    @Mock
    private MatchRepository matchRepository;
    @Mock
    private InningsRepository inningsRepository;
    @Mock
    private BallEventRepository ballEventRepository;

    @Test
    void duplicateIdempotencyKeyShortCircuitsWithoutSavingAgain() {
        MatchService service = new MatchService(
                matchRepository, inningsRepository, ballEventRepository, new MatchEngine());

        UUID matchId = UUID.randomUUID();
        MatchEntity match = new MatchEntity(
                matchId, "India", "Australia", "India", "MCG", null, 20,
                "MANUAL", null, Instant.now(), Instant.now());
        match.setCreatedByUserId(JwtTestHelper.DEFAULT_USER_ID);

        BallEventEntity existing = BallEventEntity.fromDomain(
                new com.crickbro.domain.BallEvent(
                        UUID.randomUUID(),
                        "dup-key-1",
                        matchId,
                        1,
                        1,
                        0,
                        1,
                        "Rohit",
                        "Gill",
                        "Starc",
                        4,
                        0,
                        ExtraType.NONE,
                        4,
                        true,
                        false,
                        null,
                        null,
                        null,
                        Instant.now()
                ),
                Instant.now()
        );

        when(matchRepository.findByIdForUpdate(matchId)).thenReturn(Optional.of(match));
        when(ballEventRepository.findByMatchIdAndIdempotencyKey(matchId, "dup-key-1"))
                .thenReturn(Optional.of(existing));
        when(ballEventRepository.findByMatchIdOrderByInningsNumberAscEventSequenceAsc(matchId))
                .thenReturn(List.of(existing));

        SubmitBallEventRequest request = new SubmitBallEventRequest(
                "dup-key-1", 1, 1, "Rohit", "Gill", "Starc", 4, 0, ExtraType.NONE, false, null, null, null, null);

        BallEventSubmissionResponse response = CurrentUserContext.runAs(
                JwtTestHelper.DEFAULT_USER_ID,
                () -> service.recordBallEvent(matchId, request, null)
        );

        assertThat(response.duplicate()).isTrue();
        assertThat(response.score().runs()).isEqualTo(4);
        verify(ballEventRepository, never()).saveAndFlush(any());
    }
}
