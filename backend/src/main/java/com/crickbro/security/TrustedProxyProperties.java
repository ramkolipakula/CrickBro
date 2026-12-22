package com.crickbro.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * Explicit CIDR-based trusted reverse-proxy configuration.
 * Never accepts unrestricted wildcards (/0) or arbitrary regexes.
 */
@ConfigurationProperties(prefix = "crickbro.proxy")
public record TrustedProxyProperties(
        boolean enabled,
        String trustedCidrs
) {
    @ConstructorBinding
    public TrustedProxyProperties {
        if (enabled) {
            parseAndValidateCidrs(trustedCidrs);
        }
    }

    public List<CidrBlock> parsedCidrs() {
        return parseAndValidateCidrs(trustedCidrs);
    }

    public static List<CidrBlock> parseAndValidateCidrs(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException("crickbro.proxy.trusted-cidrs must not be blank when proxy trust is enabled");
        }
        List<CidrBlock> blocks = new ArrayList<>();
        for (String token : raw.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                blocks.add(CidrBlock.parse(trimmed));
            }
        }
        if (blocks.isEmpty()) {
            throw new IllegalStateException("crickbro.proxy.trusted-cidrs must contain at least one valid CIDR");
        }
        return List.copyOf(blocks);
    }

    public static final class CidrBlock {
        private final byte[] networkBytes;
        private final int prefixLength;

        private CidrBlock(byte[] networkBytes, int prefixLength) {
            this.networkBytes = networkBytes;
            this.prefixLength = prefixLength;
        }

        public static CidrBlock parse(String cidr) {
            String[] parts = cidr.split("/", -1);
            if (parts.length > 2 || parts[0].isBlank()) {
                throw new IllegalStateException("Invalid trusted proxy CIDR: " + cidr);
            }
            byte[] addrBytes = parseIpLiteral(parts[0].trim());
            int maxBits = addrBytes.length * 8;
            int prefix = maxBits;
            if (parts.length == 2) {
                try {
                    prefix = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException ex) {
                    throw new IllegalStateException("Invalid CIDR prefix length in: " + cidr, ex);
                }
            }
            if (prefix <= 0 || prefix > maxBits) {
                throw new IllegalStateException(
                        "Trusted proxy CIDR prefix must be between 1 and " + maxBits + " (got /" + prefix + " in " + cidr + ")"
                );
            }
            return new CidrBlock(addrBytes, prefix);
        }

        public boolean matches(String ipAddress) {
            if (ipAddress == null || ipAddress.isBlank()) {
                return false;
            }
            byte[] candidate;
            try {
                candidate = parseIpLiteral(ipAddress.trim());
            } catch (IllegalStateException ex) {
                return false;
            }
            if (candidate.length != networkBytes.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            int remainingBits = prefixLength % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != networkBytes[i]) {
                    return false;
                }
            }
            if (remainingBits > 0) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                return (candidate[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
            }
            return true;
        }

        private static byte[] parseIpLiteral(String literal) {
            // Reject hostnames to avoid DNS resolution; accept only numeric IPv4/IPv6 literals.
            if (!literal.matches("^[0-9a-fA-F:.]+$")) {
                throw new IllegalStateException("Trusted proxy entry must be a numeric IP literal: " + literal);
            }
            try {
                return InetAddress.getByName(literal).getAddress();
            } catch (UnknownHostException ex) {
                throw new IllegalStateException("Invalid IP literal: " + literal, ex);
            }
        }
    }
}
