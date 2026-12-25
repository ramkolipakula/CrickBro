package com.crickbro.historical;

import com.crickbro.service.CricsheetParser;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HistoricalIngestionHardeningTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Test
    void failClosedAuthorizationInProdLocalAndSpoofedJwt() {
        UUID allowlistedLocalId = UUID.randomUUID();
        UUID randomAdminId = UUID.randomUUID();
        UUID spoofedId = UUID.randomUUID();

        // Fail closed when unconfigured in local profile
        MockEnvironment unconfiguredLocal = new MockEnvironment();
        HistoricalIngestionAuthorizationService unconfiguredSvc =
                new HistoricalIngestionAuthorizationService(unconfiguredLocal, "");
        assertWithJwt(allowlistedLocalId, Map.of(), Map.of(), () ->
                assertThatThrownBy(unconfiguredSvc::requireAuthorizedOperator)
                        .isInstanceOf(AccessDeniedException.class));

        // Local allowlist permits configured UUID, rejects unlisted UUID & user_metadata spoof
        MockEnvironment localEnv = new MockEnvironment();
        HistoricalIngestionAuthorizationService localSvc =
                new HistoricalIngestionAuthorizationService(localEnv, allowlistedLocalId.toString());
        assertWithJwt(allowlistedLocalId, Map.of(), Map.of(), () ->
                assertThat(localSvc.requireAuthorizedOperator()).isEqualTo(allowlistedLocalId));
        assertWithJwt(spoofedId, Map.of(), Map.of("role", "admin"), () ->
                assertThatThrownBy(localSvc::requireAuthorizedOperator)
                        .isInstanceOf(AccessDeniedException.class));
        assertWithJwt(randomAdminId, Map.of("role", "admin"), Map.of(), () ->
                assertThat(localSvc.requireAuthorizedOperator()).isEqualTo(randomAdminId));

        // Production profile ignores local allowlist and spoofed user_metadata; requires app_metadata.role=admin
        for (String prodProfile : new String[]{"supabase", "prod", "production"}) {
            MockEnvironment prodEnv = new MockEnvironment();
            prodEnv.setActiveProfiles(prodProfile);
            HistoricalIngestionAuthorizationService prodSvc =
                    new HistoricalIngestionAuthorizationService(prodEnv, allowlistedLocalId.toString());

            assertWithJwt(allowlistedLocalId, Map.of(), Map.of("role", "admin"), () ->
                    assertThatThrownBy(prodSvc::requireAuthorizedOperator)
                            .isInstanceOf(AccessDeniedException.class));
            assertWithJwt(randomAdminId, Map.of("role", "admin"), Map.of(), () ->
                    assertThat(prodSvc.requireAuthorizedOperator()).isEqualTo(randomAdminId));
        }
    }

    @Test
    void endpointsEnforce401And403AndNeverTrustUserMetadata() throws Exception {
        byte[] sample = minimalValidMatchJson("AuthA", "AuthB", UUID.randomUUID().toString()).getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("files", "auth-match.json", "application/json", sample);

        // Anonymous callers get 401 for import and ingestion-jobs; 200 for public datasets
        mockMvc.perform(multipart("/api/historical/import/batch").file(file))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/historical/ingestion-jobs"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/historical/ingestion-jobs/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/historical/datasets"))
                .andExpect(status().isOk());

        // Non-allowlisted authenticated user -> 403
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(file)
                        .header("Authorization", JwtTestHelper.bearerToken(JwtTestHelper.SECOND_USER_ID)))
                .andExpect(status().isForbidden());

        // Spoofed user_metadata.role = 'admin' -> 403
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(file)
                        .header("Authorization", JwtTestHelper.spoofedUserMetadataAdminBearerToken(JwtTestHelper.SECOND_USER_ID)))
                .andExpect(status().isForbidden());

        // Trusted app_metadata.role = 'admin' -> 200 even if UUID not in allowlist
        UUID adminId = UUID.randomUUID();
        MvcResult importResult = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(file)
                        .header("Authorization", JwtTestHelper.adminBearerToken(adminId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andExpect(jsonPath("$.jobStatus").value("COMPLETED"))
                .andReturn();

        String createdJobId = objectMapper.readTree(importResult.getResponse().getContentAsString()).get("jobId").asText();

        // H-01: Non-operator regular users (even authenticated) must get 403 on ingestion-jobs list & detail
        String regularUserAuth = JwtTestHelper.bearerToken(JwtTestHelper.SECOND_USER_ID);
        mockMvc.perform(get("/api/historical/ingestion-jobs")
                        .header("Authorization", regularUserAuth))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/historical/ingestion-jobs/" + createdJobId)
                        .header("Authorization", regularUserAuth))
                .andExpect(status().isForbidden());

        // H-01: Spoofed user_metadata admin also receives 403 on ingestion-jobs
        mockMvc.perform(get("/api/historical/ingestion-jobs")
                        .header("Authorization", JwtTestHelper.spoofedUserMetadataAdminBearerToken(JwtTestHelper.SECOND_USER_ID)))
                .andExpect(status().isForbidden());

        // H-01: Legitimate operator can read ingestion-jobs list & detail
        mockMvc.perform(get("/api/historical/ingestion-jobs/" + createdJobId)
                        .header("Authorization", JwtTestHelper.adminBearerToken(adminId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdJobId));

        // H-01: Public GET /api/historical/datasets must NEVER disclose operatorUserId or operator UUIDs
        mockMvc.perform(get("/api/historical/datasets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].coverage.operatorUserId").doesNotExist())
                .andExpect(jsonPath("$[*].sourceName", everyItem(not(containsString(adminId.toString())))));
    }

    @Test
    void archiveSecurityRejectsTraversalDisallowedTypesOverEntryCapAndZipBomb() throws Exception {
        String adminAuth = JwtTestHelper.adminBearerToken(UUID.randomUUID());

        // Direct .exe and .txt rejected
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "payload.exe", "application/octet-stream", "MZ".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());

        // Path traversal inside zip rejected loudly
        byte[] traversalZip = zipOf(Map.of("../traversal.json", minimalValidMatchJson("TravA", "TravB", "1")));
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "traversal.zip", "application/zip", traversalZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());
        Integer traversalPersisted = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matches WHERE team_a = 'TravA'",
                Integer.class
        );
        assertThat(traversalPersisted).isZero();

        // .exe and arbitrary .txt inside zip rejected
        byte[] exeZip = zipOf(Map.of("bin/evil.exe", "MZ"));
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "evil.zip", "application/zip", exeZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());

        byte[] txtZip = zipOf(Map.of("notes.txt", "not a cricsheet match"));
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "notes.zip", "application/zip", txtZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());

        // > 500 inspected entries rejected
        Map<String, String> tooManyEntries = new LinkedHashMap<>();
        for (int i = 0; i < 501; i++) {
            tooManyEntries.put("dir-" + i + "/", "");
        }
        byte[] overLimitZip = zipDirsOnly(501);
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "many.zip", "application/zip", overLimitZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());

        // Compression-ratio zip bomb (>100x over >64KB) rejected cleanly without persisting
        String repeatedPayload = " ".repeat(600_000);
        byte[] zipBomb = zipOf(Map.of("bomb.json", repeatedPayload));
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "bomb.zip", "application/zip", zipBomb))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest());

        // M-03: Non-ZIP bytes renamed .zip, truncated ZIP, corrupt deflate, and encrypted ZIP -> 400 (never 500)
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "fake.zip", "application/zip",
                                "NOT_A_ZIP_PAYLOAD".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        byte[] validSampleZip = zipOf(Map.of("m.json", minimalValidMatchJson("ZipCorruptA", "ZipCorruptB", "zc")));
        byte[] truncatedZip = java.util.Arrays.copyOf(validSampleZip, Math.min(validSampleZip.length, 45));
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "truncated.zip", "application/zip", truncatedZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        byte[] encryptedFlagZip = validSampleZip.clone();
        encryptedFlagZip[6] = (byte) (encryptedFlagZip[6] | 0x01);
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "encrypted.zip", "application/zip", encryptedFlagZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        byte[] corruptDeflateZip = validSampleZip.clone();
        if (corruptDeflateZip.length > 55) {
            corruptDeflateZip[46] ^= (byte) 0xFF;
            corruptDeflateZip[47] ^= (byte) 0xAA;
        }
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "corrupt.zip", "application/zip", corruptDeflateZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void partialFailureAndRetryTrackJobLifecycleAndDeduplicateIdempotently() throws Exception {
        String adminAuth = JwtTestHelper.adminBearerToken(UUID.randomUUID());
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. All-invalid upload -> FAILED job and 0 orphan match rows
        String badMissingTeams = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": { "match_type": "T20", "overs": 20, "dates": ["2024-07-01"] },
                  "innings": []
                }
                """;
        MvcResult failedResult = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "bad-" + suffix + ".json", "application/json",
                                badMissingTeams.getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(0))
                .andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.jobStatus").value("FAILED"))
                .andReturn();

        String failedJobId = objectMapper.readTree(failedResult.getResponse().getContentAsString()).get("jobId").asText();
        mockMvc.perform(get("/api/historical/ingestion-jobs/" + failedJobId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.matchesIngested").value(0))
                .andExpect(jsonPath("$.errorMessage").isNotEmpty());

        // 2. Partial batch inside zip (README.txt + valid match 1 + invalid match 2) -> COMPLETED_WITH_ERRORS
        String validOne = minimalValidMatchJson("PartialOne-" + suffix, "OppOne-" + suffix, "p1-" + suffix);
        String invalidTwo = "{\"not_cricsheet\":true}";
        Map<String, String> batchEntries = new LinkedHashMap<>();
        batchEntries.put("README.txt", "Cricsheet sample archive");
        batchEntries.put("match1.json", validOne);
        batchEntries.put("match2.json", invalidTwo);

        MvcResult partialRes = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "partial-" + suffix + ".zip", "application/zip", zipOf(batchEntries)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.jobStatus").value("COMPLETED_WITH_ERRORS"))
                .andReturn();

        JsonNode partialJson = objectMapper.readTree(partialRes.getResponse().getContentAsString());
        String partialJobId = partialJson.get("jobId").asText();
        mockMvc.perform(get("/api/historical/ingestion-jobs/" + partialJobId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED_WITH_ERRORS"))
                .andExpect(jsonPath("$.matchesIngested").value(1));

        // 3. Safe retry with original match1 + fixed match2 -> match1 skipped via SHA-256, match2 imported -> COMPLETED
        String validTwo = minimalValidMatchJson("PartialTwo-" + suffix, "OppTwo-" + suffix, "p2-" + suffix);
        Map<String, String> retryEntries = new LinkedHashMap<>();
        retryEntries.put("match1.json", validOne);
        retryEntries.put("match2.json", validTwo);

        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "retry-" + suffix + ".zip", "application/zip", zipOf(retryEntries)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andExpect(jsonPath("$.skippedDuplicateCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(0))
                .andExpect(jsonPath("$.jobStatus").value("COMPLETED"));

        Integer countMatch1 = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matches WHERE team_a = ?",
                Integer.class,
                "PartialOne-" + suffix
        );
        Integer countMatch2 = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matches WHERE team_a = ?",
                Integer.class,
                "PartialTwo-" + suffix
        );
        assertThat(countMatch1).isEqualTo(1);
        assertThat(countMatch2).isEqualTo(1);

        // Dataset & job list APIs + 404 on unknown job ID
        mockMvc.perform(get("/api/historical/datasets"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Total-Elements"));

        mockMvc.perform(get("/api/historical/ingestion-jobs")
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Total-Elements"));

        mockMvc.perform(get("/api/historical/ingestion-jobs/" + UUID.randomUUID())
                        .header("Authorization", adminAuth))
                .andExpect(status().isNotFound());

        // M-01: Duplicate re-upload of identical dataset must NOT overwrite coverage_json; failed re-upload must NOT create dataset_version
        String covTeamA = "CovTeamA-" + suffix;
        String covTeamB = "CovTeamB-" + suffix;
        String covJsonPayload = minimalValidMatchJson(covTeamA, covTeamB, "cov-" + suffix);
        byte[] covZip = zipOf(Map.of("cov.json", covJsonPayload));

        MvcResult covFirst = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "cov-" + suffix + ".zip", "application/zip", covZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andReturn();
        String covJob1Id = objectMapper.readTree(covFirst.getResponse().getContentAsString()).get("jobId").asText();
        String datasetVersionId = jdbcTemplate.queryForObject(
                "SELECT dataset_version_id::text FROM ingestion_jobs WHERE id = ?::uuid",
                String.class,
                covJob1Id
        );
        assertThat(datasetVersionId).isNotBlank();

        // Duplicate re-upload
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "cov-" + suffix + ".zip", "application/zip", covZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(0))
                .andExpect(jsonPath("$.skippedDuplicateCount").value(1));

        Integer preservedMatchesCount = jdbcTemplate.queryForObject(
                "SELECT matches_count FROM dataset_versions WHERE id = ?::uuid",
                Integer.class,
                datasetVersionId
        );
        String preservedCoverage = jdbcTemplate.queryForObject(
                "SELECT coverage_json FROM dataset_versions WHERE id = ?::uuid",
                String.class,
                datasetVersionId
        );
        assertThat(preservedMatchesCount).isEqualTo(1);
        assertThat(preservedCoverage).contains("\"T20\":1").doesNotContain("operatorUserId");

        // Re-upload of [dup valid + invalid] (0 imported, 1 skipped, 1 failed -> FAILED):
        // Phase 16 persists a rejection-audit dataset_versions row (cricsheet-rej-*, matches_count=0,
        // reconciledMatchIds=[], jobStatus=FAILED) without mutating or expanding published coverage.
        byte[] failedRetryZip = zipOf(Map.of(
                "cov.json", covJsonPayload,
                "broken.json", "{\"invalid\":true}"
        ));
        MvcResult failedDupRes = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "cov-fail-" + suffix + ".zip", "application/zip", failedRetryZip))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(0))
                .andExpect(jsonPath("$.skippedDuplicateCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.jobStatus").value("FAILED"))
                .andReturn();
        String failedDupJobId = objectMapper.readTree(failedDupRes.getResponse().getContentAsString()).get("jobId").asText();
        String linkedDatasetAfterFail = jdbcTemplate.queryForObject(
                "SELECT dataset_version_id::text FROM ingestion_jobs WHERE id = ?::uuid",
                String.class,
                failedDupJobId
        );
        assertThat(linkedDatasetAfterFail).isNotBlank().isNotEqualTo(datasetVersionId);
        Map<String, Object> rejDataset = jdbcTemplate.queryForMap(
                "SELECT version_tag, matches_count, ball_events_count, coverage_json FROM dataset_versions WHERE id = ?::uuid",
                linkedDatasetAfterFail
        );
        assertThat(rejDataset.get("version_tag").toString()).startsWith("cricsheet-rej-");
        assertThat(rejDataset.get("matches_count")).isEqualTo(0);
        assertThat(rejDataset.get("ball_events_count")).isEqualTo(0);
        var rejCov = objectMapper.readTree(rejDataset.get("coverage_json").toString());
        assertThat(rejCov.get("jobStatus").asText()).isEqualTo("FAILED");
        assertThat(rejCov.get("reconciledMatchIds")).isEmpty();
        assertThat(rejCov.get("totalArchiveFiles").asInt()).isEqualTo(2);
        assertThat(rejCov.get("duplicateRecords").asInt()).isEqualTo(1);
        assertThat(rejCov.get("unsupportedEventQuarantined").asInt()).isEqualTo(1);
        assertThat(rejCov.get("excludedRecords").asInt()).isZero();
        assertThat(rejCov.get("reconciledMatches").asInt()).isZero();

        // M-02: Trigger real PostgreSQL persistence/constraint failure (season > VARCHAR(32)) and assert sanitized diagnostics
        String overlongSeasonMatch = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["SanA-%s", "SanB-%s"],
                    "dates": ["2024-05-01"],
                    "venue": "San Stadium",
                    "event": { "name": "San Cup", "match_number": 1 },
                    "season": "%s",
                    "outcome": { "winner": "SanA-%s", "by": { "runs": 3 } }
                  },
                  "innings": [
                    {
                      "team": "SanA-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "B1", "non_striker": "B2", "bowler": "W1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "SanB-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "B3", "non_striker": "B4", "bowler": "W2", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(suffix, suffix, "2024-".repeat(12), suffix, suffix, suffix);

        MvcResult dbFailRes = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "db-fail-" + suffix + ".json", "application/json",
                                overlongSeasonMatch.getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.jobStatus").value("FAILED"))
                .andExpect(jsonPath("$.errors[0]", not(containsString("PSQLException"))))
                .andExpect(jsonPath("$.errors[0]", not(containsString("insert into"))))
                .andExpect(jsonPath("$.errors[0]", not(containsString("character varying"))))
                .andExpect(jsonPath("$.errors[0]", containsString("database validation constraint")))
                .andReturn();

        String dbFailJobId = objectMapper.readTree(dbFailRes.getResponse().getContentAsString()).get("jobId").asText();
        mockMvc.perform(get("/api/historical/ingestion-jobs/" + dbFailJobId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errorMessage", not(containsString("PSQLException"))))
                .andExpect(jsonPath("$.errorMessage", not(containsString("insert into"))));
    }

    @Test
    void rateLimiterReturns429AndV8RlsHidesJobsFromAnonymousRole() throws Exception {
        UUID rateAdminId = UUID.randomUUID();
        String adminAuth = JwtTestHelper.adminBearerToken(rateAdminId);

        // Default limit is 20 requests/60s -> 21st triggers 429 with Retry-After
        MockMultipartFile badExtFile = new MockMultipartFile(
                "files", "probe.txt", "text/plain", "rate-check".getBytes(StandardCharsets.UTF_8)
        );
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(multipart("/api/historical/import/batch")
                            .file(badExtFile)
                            .header("Authorization", adminAuth))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(badExtFile)
                        .header("Authorization", adminAuth))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));

        // V8 RLS: crickbro_app with empty app.current_user_id must see 0 rows in ingestion_jobs
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Integer anonymousVisibleJobs = tx.execute(status -> {
            status.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingestion_jobs", Integer.class);
        });
        assertThat(anonymousVisibleJobs).isZero();
    }

    @Test
    void rateLimiterSeparatesBrowseAndImportStoresAndResistsFlushByBrowseFlood() {
        HistoricalRateLimiter isolatedLimiter = new HistoricalRateLimiter(2, 5, 60);
        UUID operatorId = UUID.randomUUID();

        isolatedLimiter.checkImportAllowed(operatorId, "10.0.0.1");
        isolatedLimiter.checkImportAllowed(operatorId, "10.0.0.1");

        // Flood 5000 distinct browse IPs (> MAX_BROWSE_KEYS=4096); must NEVER clear active import buckets
        for (int i = 0; i < 5000; i++) {
            try {
                isolatedLimiter.checkBrowseAllowed(null, "172.16." + (i / 256) + "." + (i % 256));
            } catch (RateLimitExceededException ignored) {
                // Expected once browse store reaches capacity and spills into shared overflow
            }
        }

        assertThatThrownBy(() -> isolatedLimiter.checkImportAllowed(operatorId, "10.0.0.1"))
                .isInstanceOf(RateLimitExceededException.class);

        // Authenticated browse uses user identity independently from shared client IP
        HistoricalRateLimiter userScopedLimiter = new HistoricalRateLimiter(2, 5, 60);
        UUID viewerA = UUID.randomUUID();
        UUID viewerB = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            userScopedLimiter.checkBrowseAllowed(viewerA, "203.0.113.10");
        }
        assertThatThrownBy(() -> userScopedLimiter.checkBrowseAllowed(viewerA, "203.0.113.10"))
                .isInstanceOf(RateLimitExceededException.class);
        userScopedLimiter.checkBrowseAllowed(viewerB, "203.0.113.10");
    }

    @Test
    void lowFindingsHardeningPathLengthBatchEntriesConcurrencyStrictUtf8StaleJobAndTossMetadata() throws Exception {
        UUID adminId = UUID.randomUUID();
        String adminAuth = JwtTestHelper.adminBearerToken(adminId);
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // L-05 part 1: Insert stale RUNNING job (>30 min old); next batch must reconcile it to FAILED
        UUID staleJobId = UUID.randomUUID();
        TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
        writeTx.executeWithoutResult(st -> jdbcTemplate.update(
                """
                INSERT INTO ingestion_jobs (id, dataset_version_id, status, source_name, files_processed, matches_ingested, matches_skipped, error_message, started_at, completed_at)
                VALUES (?, NULL, 'RUNNING', 'CRICSHEET:stale', 1, 0, 0, NULL, NOW() - INTERVAL '45 minutes', NULL)
                """,
                staleJobId
        ));

        // L-01 + L-05 part 2: Nested ZIP path > 120 chars + toss & player_of_match persistence
        String deepPath = "matches/2024/indian_premier_league/very/deep/directory/hierarchy/exceeding/one/hundred/twenty/characters/match-" + suffix + ".json";
        assertThat(deepPath.length()).isGreaterThan(120);
        String matchWithMeta = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["MetaA-%s", "MetaB-%s"],
                    "dates": ["2024-05-02"],
                    "venue": "Meta Oval %s",
                    "event": { "name": "Meta Cup", "match_number": 7 },
                    "season": "2024",
                    "toss": { "winner": "MetaB-%s", "decision": "field" },
                    "player_of_match": ["Bat A1"],
                    "outcome": { "winner": "MetaA-%s", "by": { "runs": 3 } }
                  },
                  "innings": [
                    {
                      "team": "MetaA-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Bat A1", "non_striker": "Bat A2", "bowler": "Bowl B1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "MetaB-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Bat B1", "non_striker": "Bat B2", "bowler": "Bowl A1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(suffix, suffix, suffix, suffix, suffix, suffix, suffix);

        MvcResult importRes = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "deep-" + suffix + ".zip", "application/zip",
                                zipOf(Map.of(deepPath, matchWithMeta))))
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andReturn();

        String importedMatchId = objectMapper.readTree(importRes.getResponse().getContentAsString())
                .path("importedMatches").get(0).path("matchId").asText();
        String storedExtId = jdbcTemplate.queryForObject(
                "SELECT external_match_id FROM matches WHERE id = ?",
                String.class,
                UUID.fromString(importedMatchId)
        );
        assertThat(storedExtId).hasSizeLessThanOrEqualTo(120);

        mockMvc.perform(get("/api/historical/matches").param("q", "MetaA-" + suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].matchId").value(importedMatchId))
                .andExpect(jsonPath("$[0].tossWinnerTeam").value("MetaB-" + suffix))
                .andExpect(jsonPath("$[0].tossDecision").value("field"))
                .andExpect(jsonPath("$[0].playerOfMatch").value("Bat A1"));

        // L-04: Non-multipart / broken multipart boundary returns controlled 400 JSON (not 500 stack leak)
        mockMvc.perform(post("/api/historical/import/batch")
                        .contentType("multipart/form-data; boundary=broken-boundary")
                        .content("--broken-boundary")
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("multipart")));

        Map<String, Object> staleRow = jdbcTemplate.queryForMap(
                "SELECT status, error_message, completed_at FROM ingestion_jobs WHERE id = ?",
                staleJobId
        );
        assertThat(staleRow.get("status")).isEqualTo("FAILED");
        assertThat(staleRow.get("completed_at")).isNotNull();
        assertThat(staleRow.get("error_message").toString()).contains("stale RUNNING");

        // L-02: Cumulative > 500 inspected entries across two ZIPs in one batch is rejected cleanly
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "part1.zip", "application/zip", zipDirsOnly(260)))
                        .file(new MockMultipartFile("files", "part2.zip", "application/zip", zipDirsOnly(260)))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("500")));

        // L-04: Malformed UTF-8 bytes in both raw JSON and ZIP entry rejected with 400 (no silent U+FFFD replacement)
        byte[] badUtf8 = new byte[]{'{', (byte) 0xFF, (byte) 0xFE, '}'};
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "bad-utf8.json", "application/json", badUtf8))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("invalid UTF-8")));

        ByteArrayOutputStream badZipBaos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(badZipBaos, StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("bad-entry.json"));
            zos.write(badUtf8);
            zos.closeEntry();
        }
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(new MockMultipartFile("files", "bad-utf8.zip", "application/zip", badZipBaos.toByteArray()))
                        .header("Authorization", adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("invalid UTF-8")));

        // L-03: Concurrent ingestion of identical SHA-256 JSON yields exactly 1 import + 1 duplicate skip (via pg_advisory_xact_lock)
        String concJson = minimalValidMatchJson("ConcA-" + suffix, "ConcB-" + suffix, "conc-" + suffix);
        String concSha = CricsheetParser.computeSha256(concJson);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<HistoricalIngestionService.BatchImportResponse> task = () -> {
                ready.countDown();
                startGate.await(5, TimeUnit.SECONDS);
                return ingestionService.importRawPayloads(List.of(
                        new HistoricalIngestionService.ImportEntry("conc-" + suffix + ".json", concJson)
                ));
            };
            Future<HistoricalIngestionService.BatchImportResponse> f1 = pool.submit(task);
            Future<HistoricalIngestionService.BatchImportResponse> f2 = pool.submit(task);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            startGate.countDown();

            HistoricalIngestionService.BatchImportResponse r1 = f1.get(15, TimeUnit.SECONDS);
            HistoricalIngestionService.BatchImportResponse r2 = f2.get(15, TimeUnit.SECONDS);
            assertThat(r1.importedCount() + r2.importedCount()).isEqualTo(1);
            assertThat(r1.skippedDuplicateCount() + r2.skippedDuplicateCount()).isEqualTo(1);
            assertThat(r1.failedCount() + r2.failedCount()).isZero();
        } finally {
            pool.shutdownNow();
        }
        Integer persistedConcRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matches WHERE payload_sha256 = ? AND canonical_archive = TRUE",
                Integer.class,
                concSha
        );
        assertThat(persistedConcRows).isEqualTo(1);
    }

    private static void assertWithJwt(
            UUID userId,
            Map<String, Object> appMetadata,
            Map<String, Object> userMetadata,
            Runnable assertion
    ) {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(userId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("app_metadata", appMetadata)
                .claim("user_metadata", userMetadata)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        try {
            assertion.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static byte[] zipOf(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

    private static byte[] zipDirsOnly(int dirCount) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            for (int i = 0; i < dirCount; i++) {
                zos.putNextEntry(new ZipEntry("entry-" + i + "/"));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

    private static String minimalValidMatchJson(String teamA, String teamB, String seed) {
        return """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["%s", "%s"],
                    "dates": ["2024-05-01"],
                    "venue": "Hardening Ground %s",
                    "event": { "name": "Hardening Cup", "match_number": 1 },
                    "season": "2024",
                    "outcome": { "winner": "%s", "by": { "runs": 3 } }
                  },
                  "innings": [
                    {
                      "team": "%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Bat A1", "non_striker": "Bat A2", "bowler": "Bowl B1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Bat B1", "non_striker": "Bat B2", "bowler": "Bowl A1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(teamA, teamB, seed, teamA, teamA, teamB);
    }
}
