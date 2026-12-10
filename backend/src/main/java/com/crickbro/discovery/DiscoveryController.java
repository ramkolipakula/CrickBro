package com.crickbro.discovery;

import com.crickbro.discovery.DiscoveryService.NotificationItemDto;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.SearchResponseDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.discovery.DiscoveryService.UserPreferenceDto;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Discovery & Preferences", description = "Search, player & team profiles, notifications, and persisted user settings")
public class DiscoveryController {

    private final DiscoveryService service;

    public DiscoveryController(DiscoveryService service) {
        this.service = service;
    }

    @GetMapping("/discovery/search")
    public SearchResponseDto search(@RequestParam(defaultValue = "") String q) {
        return service.search(q);
    }

    @GetMapping("/discovery/players/{name}")
    public PlayerProfileDto getPlayer(@PathVariable String name) {
        return service.getPlayerProfile(name);
    }

    @GetMapping("/discovery/teams/{name}")
    public TeamProfileDto getTeam(@PathVariable String name) {
        return service.getTeamProfile(name);
    }

    @GetMapping("/discovery/notifications")
    public List<NotificationItemDto> getNotifications() {
        return service.getNotifications();
    }

    @GetMapping("/preferences")
    public UserPreferenceDto getPreferences(@RequestParam(required = false) String clientId) {
        return service.getPreferences(clientId);
    }

    @PutMapping("/preferences")
    public UserPreferenceDto savePreferences(@Valid @RequestBody UserPreferenceDto request) {
        return service.savePreferences(request);
    }
}
