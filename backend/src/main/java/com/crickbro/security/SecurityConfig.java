package com.crickbro.security;

import com.crickbro.api.dto.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            SupabaseJwtUserSyncFilter userSyncFilter,
            ObjectMapper objectMapper
    ) throws Exception {
        AuthenticationEntryPoint entryPoint = (req, res, ex) ->
                writeError(res, req, objectMapper, HttpStatus.UNAUTHORIZED, "Authentication required");
        AccessDeniedHandler deniedHandler = (req, res, ex) ->
                writeError(res, req, objectMapper, HttpStatus.FORBIDDEN, "Access denied");

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/live-matches/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/matches/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/historical/ingestion-jobs/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/historical/**").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/historical/scenarios/search",
                                "/api/historical/tactical-decisions/search").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/intelligence/win-probability/evaluation",
                                "/api/intelligence/ml/evaluations",
                                "/api/intelligence/ml/drift",
                                "/api/intelligence/calibration",
                                "/api/intelligence/player-forecast",
                                "/api/intelligence/tournament/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/analytics/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/discovery/notifications").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/discovery/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/reels", "/api/reels/*/comments", "/api/creators/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/streaming/hub").permitAll()
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.decoder(jwtDecoder))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler)
                )
                .addFilterAfter(userSyncFilter, BearerTokenAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public JwtDecoder jwtDecoder(
            @Value("${crickbro.security.jwt.jwks-uri:}") String jwksUri,
            @Value("${crickbro.security.jwt.issuer-uri:}") String issuerUri,
            @Value("${crickbro.security.jwt.secret:}") String hs256Secret,
            @Value("${crickbro.security.jwt.audience:authenticated}") String expectedAudience,
            @Value("${crickbro.security.jwt.allow-hs256:true}") boolean allowHs256,
            Environment environment,
            RestTemplateBuilder restTemplateBuilder
    ) {
        boolean prodLike = environment.acceptsProfiles(Profiles.of("supabase", "prod", "production"));
        NimbusJwtDecoder decoder;
        if (jwksUri != null && !jwksUri.isBlank()) {
            RestTemplate restTemplate = restTemplateBuilder
                    .connectTimeout(Duration.ofSeconds(3))
                    .readTimeout(Duration.ofSeconds(5))
                    .build();
            decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri.trim())
                    .jwsAlgorithms(algs -> {
                        algs.add(SignatureAlgorithm.ES256);
                        algs.add(SignatureAlgorithm.RS256);
                    })
                    .restOperations(restTemplate)
                    .build();
        } else if (!prodLike && allowHs256 && hs256Secret != null && hs256Secret.getBytes(StandardCharsets.UTF_8).length >= 32) {
            SecretKeySpec key = new SecretKeySpec(hs256Secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            decoder = NimbusJwtDecoder.withSecretKey(key)
                    .macAlgorithm(MacAlgorithm.HS256)
                    .build();
        } else {
            throw new IllegalStateException(
                    "JWT verifier configuration is required: set SUPABASE_JWKS_URI (ES256/RS256) or a >=32-byte local HS256 secret"
            );
        }

        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(new JwtTimestampValidator(Duration.ofSeconds(30)));
        if (issuerUri != null && !issuerUri.isBlank()) {
            validators.add(new JwtIssuerValidator(issuerUri.trim()));
        } else if (prodLike) {
            throw new IllegalStateException("SUPABASE_JWT_ISSUER_URI is required in supabase/prod profiles");
        }
        validators.add(audienceValidator(expectedAudience));
        validators.add(uuidSubjectValidator());

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        return decoder;
    }

    private OAuth2TokenValidator<Jwt> audienceValidator(String expectedAudience) {
        return jwt -> {
            List<String> aud = jwt.getAudience();
            if (aud != null && aud.contains(expectedAudience)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Required audience '" + expectedAudience + "' is missing", null)
            );
        };
    }

    private OAuth2TokenValidator<Jwt> uuidSubjectValidator() {
        return jwt -> {
            String sub = jwt.getSubject();
            if (sub != null && !sub.isBlank()) {
                try {
                    UUID.fromString(sub);
                    return OAuth2TokenValidatorResult.success();
                } catch (IllegalArgumentException ignored) {
                }
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Subject claim 'sub' must be a valid UUID", null)
            );
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${crickbro.cors.allowed-origins}") String[] allowedOrigins
    ) {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOriginPatterns(Arrays.asList(allowedOrigins));
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-Id", "X-Idempotency-Key"));
        cfg.setExposedHeaders(List.of("X-Page", "X-Size", "X-Total-Elements", "X-Total-Pages", "X-Correlation-Id", "X-Model-Source", "X-Model-Version"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cfg);
        return source;
    }

    private static void writeError(
            HttpServletResponse response,
            HttpServletRequest request,
            ObjectMapper objectMapper,
            HttpStatus status,
            String message
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI(),
                null,
                org.slf4j.MDC.get("correlationId")
        );
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
