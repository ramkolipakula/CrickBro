package com.crickbro.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Holds the canonical authenticated user UUID (Supabase JWT sub == user_profiles.id)
 * for the current request/transaction thread so RlsAwareJpaTransactionManager can
 * propagate it to PostgreSQL via transaction-local set_config('app.current_user_id', ?, true).
 */
public final class CurrentUserContext {

    private static final ThreadLocal<UUID> OVERRIDE_USER_ID = new ThreadLocal<>();

    private CurrentUserContext() {
    }

    public static Optional<UUID> currentUserId() {
        UUID override = OVERRIDE_USER_ID.get();
        if (override != null) {
            return Optional.of(override);
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Jwt jwt) {
            try {
                if (jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
                    return Optional.of(UUID.fromString(jwt.getSubject()));
                }
            } catch (IllegalArgumentException ignored) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    public static UUID requireCurrentUserId() {
        return currentUserId().orElseThrow(() ->
                new org.springframework.security.access.AccessDeniedException("Authentication required"));
    }

    public static void set(UUID userId) {
        if (userId == null) {
            OVERRIDE_USER_ID.remove();
        } else {
            OVERRIDE_USER_ID.set(userId);
        }
    }

    public static void clear() {
        OVERRIDE_USER_ID.remove();
    }

    public static <T> T runAs(UUID userId, Supplier<T> action) {
        UUID previous = OVERRIDE_USER_ID.get();
        set(userId);
        try {
            return action.get();
        } finally {
            set(previous);
        }
    }

    public static void runAs(UUID userId, Runnable action) {
        UUID previous = OVERRIDE_USER_ID.get();
        set(userId);
        try {
            action.run();
        } finally {
            set(previous);
        }
    }
}
