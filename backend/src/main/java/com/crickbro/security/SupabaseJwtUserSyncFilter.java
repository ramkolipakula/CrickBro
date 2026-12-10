package com.crickbro.security;

import com.crickbro.persistence.UserProfileEntity;
import com.crickbro.persistence.UserProfileRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Synchronizes the verified Supabase JWT sub UUID into user_profiles (id = sub)
 * inside a transaction-local RLS context before controller/service execution.
 */
@Component
public class SupabaseJwtUserSyncFilter extends OncePerRequestFilter {

    private final UserProfileRepository userProfileRepository;
    private final TransactionTemplate transactionTemplate;

    public SupabaseJwtUserSyncFilter(
            UserProfileRepository userProfileRepository,
            TransactionTemplate transactionTemplate
    ) {
        this.userProfileRepository = userProfileRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Jwt jwt) {
            UUID userId = UUID.fromString(jwt.getSubject());
            CurrentUserContext.runAs(userId, () -> {
                upsertProfile(userId, jwt);
                try {
                    filterChain.doFilter(request, response);
                } catch (IOException | ServletException e) {
                    throw new WrappedFilterException(e);
                }
            });
            return;
        }
        try {
            filterChain.doFilter(request, response);
        } catch (WrappedFilterException ex) {
            if (ex.getCause() instanceof IOException io) throw io;
            if (ex.getCause() instanceof ServletException se) throw se;
            throw ex;
        }
    }

    private void upsertProfile(UUID userId, Jwt jwt) {
        String email = jwt.getClaimAsString("email");
        String displayName = extractDisplayName(jwt);
        transactionTemplate.executeWithoutResult(status -> {
            Instant now = Instant.now();
            UserProfileEntity profile = userProfileRepository.findById(userId).orElse(null);
            if (profile == null) {
                userProfileRepository.save(new UserProfileEntity(userId, email, displayName, now, now));
            } else {
                boolean changed = false;
                if (email != null && !email.equals(profile.getEmail())) {
                    profile.setEmail(email);
                    changed = true;
                }
                if (displayName != null && !displayName.equals(profile.getDisplayName())) {
                    profile.setDisplayName(displayName);
                    changed = true;
                }
                if (changed) {
                    profile.setUpdatedAt(now);
                    userProfileRepository.save(profile);
                }
            }
        });
    }

    private String extractDisplayName(Jwt jwt) {
        String name = jwt.getClaimAsString("name");
        if (name != null && !name.isBlank()) {
            return truncate(name, 120);
        }
        Object meta = jwt.getClaim("user_metadata");
        if (meta instanceof Map<?, ?> map) {
            Object fullName = map.get("full_name");
            if (fullName == null) fullName = map.get("name");
            if (fullName != null && !fullName.toString().isBlank()) {
                return truncate(fullName.toString(), 120);
            }
        }
        String email = jwt.getClaimAsString("email");
        if (email != null && email.contains("@")) {
            return truncate(email.substring(0, email.indexOf('@')), 120);
        }
        return "CrickBro Fan";
    }

    private static String truncate(String s, int max) {
        String trimmed = s.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static final class WrappedFilterException extends RuntimeException {
        WrappedFilterException(Throwable cause) {
            super(cause);
        }
    }
}
