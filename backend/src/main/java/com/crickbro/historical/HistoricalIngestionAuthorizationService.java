package com.crickbro.historical;

import com.crickbro.security.CurrentUserContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Enforces fail-closed authorization for canonical archive ingestion:
 * <ul>
 *     <li>Production profiles ({@code supabase}, {@code prod}, {@code production}) require trusted
 *     Supabase JWT claim {@code app_metadata.role == 'admin'} (never {@code user_metadata}).</li>
 *     <li>Local/development profiles accept {@code app_metadata.role == 'admin'} OR explicit membership
 *     in {@code crickbro.ingestion.allowed-user-ids}.</li>
 *     <li>Fails closed with {@link AccessDeniedException} when neither mechanism is satisfied.</li>
 * </ul>
 */
@Service
public class HistoricalIngestionAuthorizationService {

    private final Environment environment;
    private final Set<UUID> allowedUserIds;

    public HistoricalIngestionAuthorizationService(
            Environment environment,
            @Value("${crickbro.ingestion.allowed-user-ids:}") String rawAllowedUserIds
    ) {
        this.environment = environment;
        this.allowedUserIds = parseAllowedUserIds(rawAllowedUserIds);
    }

    public UUID requireAuthorizedOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Authentication required for historical ingestion");
        }
        UUID userId = CurrentUserContext.currentUserId()
                .orElseThrow(() -> new AccessDeniedException("Authenticated user ID is required for historical ingestion"));

        Jwt jwt = authentication.getPrincipal() instanceof Jwt j ? j : null;
        if (hasTrustedAdminRole(jwt)) {
            return userId;
        }

        boolean prodLike = isProductionLikeProfile();
        if (!prodLike && allowedUserIds.contains(userId)) {
            return userId;
        }

        throw new AccessDeniedException(prodLike
                ? "Historical ingestion requires Supabase app_metadata.role = 'admin'"
                : "Historical ingestion requires trusted admin role or configured local operator allowlist");
    }

    public boolean isCurrentUserAuthorized() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        UUID userId = CurrentUserContext.currentUserId().orElse(null);
        if (userId == null) {
            return false;
        }
        Jwt jwt = authentication.getPrincipal() instanceof Jwt j ? j : null;
        if (hasTrustedAdminRole(jwt)) {
            return true;
        }
        return !isProductionLikeProfile() && allowedUserIds.contains(userId);
    }

    private boolean isProductionLikeProfile() {
        return environment != null && environment.acceptsProfiles(Profiles.of("supabase", "prod", "production"));
    }

    private static boolean hasTrustedAdminRole(Jwt jwt) {
        if (jwt == null) {
            return false;
        }
        // Only inspect Supabase server-managed app_metadata; never trust user_metadata.
        Object rawAppMetadata = jwt.getClaim("app_metadata");
        if (!(rawAppMetadata instanceof Map<?, ?> appMetadata)) {
            return false;
        }
        Object roleObj = appMetadata.get("role");
        if (roleObj instanceof String roleStr) {
            return "admin".equalsIgnoreCase(roleStr.trim());
        }
        return false;
    }

    private static Set<UUID> parseAllowedUserIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptySet();
        }
        Set<UUID> parsed = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                parsed.add(UUID.fromString(trimmed));
            }
        }
        return Collections.unmodifiableSet(parsed);
    }

    public String formatOperatorLabel(UUID userId) {
        if (userId == null) {
            return "CRICSHEET";
        }
        String label = "CRICSHEET:" + userId.toString().toLowerCase(Locale.ROOT);
        return label.length() <= 120 ? label : label.substring(0, 120);
    }
}
