package com.crickbro.security;

import com.crickbro.support.PostgresIntegrationTestSupport;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ForwardHeadersRateLimitTest {

    @Test
    void rejectsWildcardZeroPrefixAndInvalidCidrs() {
        assertThatThrownBy(() -> new TrustedProxyProperties(true, "0.0.0.0/0"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("/0");
        assertThatThrownBy(() -> new TrustedProxyProperties(true, "::/0"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TrustedProxyProperties(true, "not-a-cidr"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void filterResolvesRightMostUntrustedIpAndForwardedProtoOnlyForTrustedCidrs() throws Exception {
        TrustedProxyProperties props = new TrustedProxyProperties(true, "10.0.0.0/8, 172.16.0.0/12, ::1/128");
        TrustedProxyForwardedHeaderFilter filter = new TrustedProxyForwardedHeaderFilter(props);

        // Trusted proxy IPv4 CIDR (10.24.5.9) with spoofed left hop + real client + trusted hop
        MockHttpServletRequest trustedReq = new MockHttpServletRequest("GET", "/api/historical/venues");
        trustedReq.setRemoteAddr("10.24.5.9");
        trustedReq.addHeader("X-Forwarded-For", "192.0.2.99, 198.51.100.42, 172.16.4.8");
        trustedReq.addHeader("X-Forwarded-Proto", "https");

        AtomicReference<HttpServletRequest> captured = new AtomicReference<>();
        FilterChain captureChain = (req, res) -> captured.set((HttpServletRequest) req);
        filter.doFilter(trustedReq, new MockHttpServletResponse(), captureChain);

        assertThat(captured.get().getRemoteAddr()).isEqualTo("198.51.100.42");
        assertThat(captured.get().getScheme()).isEqualTo("https");
        assertThat(captured.get().isSecure()).isTrue();
        assertThat(captured.get().getServerPort()).isEqualTo(443);

        // Untrusted source (203.0.113.5) cannot spoof IP or protocol
        MockHttpServletRequest untrustedReq = new MockHttpServletRequest("GET", "/api/historical/venues");
        untrustedReq.setRemoteAddr("203.0.113.5");
        untrustedReq.setScheme("http");
        untrustedReq.setServerPort(8080);
        untrustedReq.addHeader("X-Forwarded-For", "198.51.100.42");
        untrustedReq.addHeader("X-Forwarded-Proto", "https");

        filter.doFilter(untrustedReq, new MockHttpServletResponse(), captureChain);
        assertThat(captured.get().getRemoteAddr()).isEqualTo("203.0.113.5");
        assertThat(captured.get().getScheme()).isEqualTo("http");
        assertThat(captured.get().isSecure()).isFalse();
        assertThat(captured.get().getServerPort()).isEqualTo(8080);
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @AutoConfigureTestRestTemplate
    @TestPropertySource(properties = {
            "crickbro.proxy.enabled=true",
            "crickbro.proxy.trusted-cidrs=127.0.0.1/32,10.0.0.0/8,::1/128",
            "crickbro.historical.rate-limit.browse-max-requests=2",
            "crickbro.historical.rate-limit.window-seconds=60",
            "crickbro.security.jwt.secret=test-local-hs256-secret-key-at-least-32-bytes-long"
    })
    class TrustedProxyTests extends PostgresIntegrationTestSupport {

        @Autowired
        private TestRestTemplate restTemplate;

        @Test
        void trustedProxyHonorsCidrXForwardedForForIndependentClientRateLimits() {
            HttpHeaders clientA = new HttpHeaders();
            // Multi-hop with trusted internal proxy 10.1.2.3 on right -> resolves 198.51.100.10
            clientA.set("X-Forwarded-For", "203.0.113.55, 198.51.100.10, 10.1.2.3");
            clientA.set("X-Forwarded-Proto", "https");

            HttpHeaders clientB = new HttpHeaders();
            clientB.set("X-Forwarded-For", "198.51.100.20");
            clientB.set("X-Forwarded-Proto", "https");

            assertThat(callBrowse(clientA).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(callBrowse(clientA).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(callBrowse(clientA).getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

            // Client B behind the same trusted CIDR proxy has an independent rate-limit bucket
            assertThat(callBrowse(clientB).getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        private ResponseEntity<String> callBrowse(HttpHeaders headers) {
            return restTemplate.exchange(
                    "/api/historical/venues",
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    String.class
            );
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @AutoConfigureTestRestTemplate
    @TestPropertySource(properties = {
            "crickbro.proxy.enabled=true",
            // Only 10.200.0.0/24 is trusted; localhost test caller (127.0.0.1) is UNTRUSTED
            "crickbro.proxy.trusted-cidrs=10.200.0.0/24",
            "crickbro.historical.rate-limit.browse-max-requests=2",
            "crickbro.historical.rate-limit.window-seconds=60",
            "crickbro.security.jwt.secret=test-local-hs256-secret-key-at-least-32-bytes-long"
    })
    class UntrustedProxyTests extends PostgresIntegrationTestSupport {

        @Autowired
        private TestRestTemplate restTemplate;

        @Test
        void untrustedSourceCannotSpoofXForwardedForToBypassRateLimit() {
            HttpHeaders spoofedA = new HttpHeaders();
            spoofedA.set("X-Forwarded-For", "203.0.113.1");

            HttpHeaders spoofedB = new HttpHeaders();
            spoofedB.set("X-Forwarded-For", "203.0.113.2");

            HttpHeaders spoofedC = new HttpHeaders();
            spoofedC.set("X-Forwarded-For", "203.0.113.3");

            // All 3 spoofed headers share the real socket IP (127.0.0.1) bucket
            assertThat(callBrowse(spoofedA).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(callBrowse(spoofedB).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(callBrowse(spoofedC).getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        }

        private ResponseEntity<String> callBrowse(HttpHeaders headers) {
            return restTemplate.exchange(
                    "/api/historical/venues",
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    String.class
            );
        }
    }
}
