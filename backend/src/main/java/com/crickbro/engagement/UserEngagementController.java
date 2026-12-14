package com.crickbro.engagement;

import com.crickbro.api.PaginationHeaders;
import com.crickbro.engagement.UserEngagementService.SaveMatchRequest;
import com.crickbro.engagement.UserEngagementService.SavePlayerRequest;
import com.crickbro.engagement.UserEngagementService.SavedMatchDto;
import com.crickbro.engagement.UserEngagementService.SavedPlayerDto;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/users")
@Tag(name = "User Engagement", description = "Authenticated user saved matches and followed players")
public class UserEngagementController {

    private final UserEngagementService service;

    public UserEngagementController(UserEngagementService service) {
        this.service = service;
    }

    @GetMapping("/saved-matches")
    public ResponseEntity<List<SavedMatchDto>> listSavedMatches(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(service.listSavedMatches(page, size));
    }

    @PostMapping("/saved-matches")
    public SavedMatchDto saveMatch(@Valid @RequestBody SaveMatchRequest request) {
        return service.saveMatch(request);
    }

    @DeleteMapping("/saved-matches/{matchId}")
    public ResponseEntity<Void> removeSavedMatch(
            @PathVariable String matchId,
            @RequestParam(required = false) String matchSource
    ) {
        service.removeSavedMatch(matchId, matchSource);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/saved-players")
    public ResponseEntity<List<SavedPlayerDto>> listSavedPlayers(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(service.listSavedPlayers(page, size));
    }

    @PostMapping("/saved-players")
    public SavedPlayerDto savePlayer(@Valid @RequestBody SavePlayerRequest request) {
        return service.savePlayer(request);
    }

    @DeleteMapping("/saved-players/{playerName}")
    public ResponseEntity<Void> removeSavedPlayer(@PathVariable String playerName) {
        service.removeSavedPlayer(playerName);
        return ResponseEntity.noContent().build();
    }
}
