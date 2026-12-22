package com.crickbro.security;

import com.crickbro.security.TrustedProxyProperties.CidrBlock;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.util.List;
import java.util.Locale;

/**
 * Enforces CIDR-based reverse-proxy trust for X-Forwarded-For and X-Forwarded-Proto.
 * Spoofed forwarding headers from untrusted sources are completely ignored.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE - 10)
public class TrustedProxyForwardedHeaderFilter extends OncePerRequestFilter {

    private final boolean enabled;
    private final List<CidrBlock> trustedCidrs;

    public TrustedProxyForwardedHeaderFilter(TrustedProxyProperties properties) {
        this.enabled = properties != null && properties.enabled();
        this.trustedCidrs = this.enabled ? properties.parsedCidrs() : List.of();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!enabled || !isTrustedIp(request.getRemoteAddr())) {
            filterChain.doFilter(request, response);
            return;
        }

        String resolvedClientIp = resolveClientIpFromXff(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
        String resolvedScheme = resolveScheme(request.getHeader("X-Forwarded-Proto"), request.getScheme());
        boolean resolvedSecure = "https".equalsIgnoreCase(resolvedScheme);
        int resolvedPort = resolvePort(request.getHeader("X-Forwarded-Port"), resolvedScheme, request.getServerPort());

        HttpServletRequest wrapped = new HttpServletRequestWrapper(request) {
            @Override
            public String getRemoteAddr() {
                return resolvedClientIp;
            }

            @Override
            public String getRemoteHost() {
                return resolvedClientIp;
            }

            @Override
            public String getScheme() {
                return resolvedScheme;
            }

            @Override
            public boolean isSecure() {
                return resolvedSecure;
            }

            @Override
            public int getServerPort() {
                return resolvedPort;
            }
        };

        filterChain.doFilter(wrapped, response);
    }

    private boolean isTrustedIp(String ip) {
        for (CidrBlock block : trustedCidrs) {
            if (block.matches(ip)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Walks X-Forwarded-For from right to left, skipping trusted proxy hops,
     * and returns the first untrusted valid numeric IP literal.
     */
    private String resolveClientIpFromXff(String xff, String fallbackRemoteAddr) {
        if (xff == null || xff.isBlank()) {
            return fallbackRemoteAddr;
        }
        String[] hops = xff.split(",");
        String candidateFallback = null;
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            if (!isValidNumericIp(hop)) {
                return fallbackRemoteAddr;
            }
            candidateFallback = hop;
            if (!isTrustedIp(hop)) {
                return hop;
            }
        }
        return candidateFallback != null ? candidateFallback : fallbackRemoteAddr;
    }

    private static boolean isValidNumericIp(String value) {
        if (value == null || !value.matches("^[0-9a-fA-F:.]+$")) {
            return false;
        }
        try {
            InetAddress.getByName(value);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static String resolveScheme(String protoHeader, String fallbackScheme) {
        if (protoHeader == null || protoHeader.isBlank()) {
            return fallbackScheme;
        }
        String first = protoHeader.split(",")[0].trim().toLowerCase(Locale.ROOT);
        if ("https".equals(first) || "http".equals(first)) {
            return first;
        }
        return fallbackScheme;
    }

    private static int resolvePort(String portHeader, String resolvedScheme, int fallbackPort) {
        if (portHeader != null && !portHeader.isBlank()) {
            try {
                int parsed = Integer.parseInt(portHeader.split(",")[0].trim());
                if (parsed >= 1 && parsed <= 65535) {
                    return parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if ("https".equalsIgnoreCase(resolvedScheme)) {
            return 443;
        }
        if ("http".equalsIgnoreCase(resolvedScheme)) {
            return 80;
        }
        return fallbackPort;
    }
}
