package com.crickbro.historical;

import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.ResourceNotFoundException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class HistoricalDatasetService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final HistoricalIngestionAuthorizationService authorizationService;

    public HistoricalDatasetService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this(jdbcTemplate, objectMapper, null);
    }

    @Autowired
    public HistoricalDatasetService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            @Autowired(required = false) HistoricalIngestionAuthorizationService authorizationService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.authorizationService = authorizationService;
    }

    @Transactional(readOnly = true)
    public Page<DatasetVersionSummary> listDatasetVersions(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        int offset = safePage * safeSize;

        Long totalObj = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dataset_versions", Long.class);
        long total = totalObj != null ? totalObj : 0L;
        if (total == 0L || offset >= total) {
            return new PageImpl<>(List.of(), PageRequest.of(safePage, safeSize), total);
        }

        List<DatasetVersionSummary> rows = jdbcTemplate.query(
                """
                SELECT id, version_tag, source_name, manifest_sha256, matches_count,
                       ball_events_count, super_over_innings_count, coverage_json, created_at
                FROM dataset_versions
                ORDER BY created_at DESC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNum) -> mapDatasetVersion(rs),
                safeSize,
                offset
        );
        return new PageImpl<>(rows, PageRequest.of(safePage, safeSize), total);
    }

    @Transactional(readOnly = true)
    public Page<IngestionJobSummary> listIngestionJobs(int page, int size) {
        if (authorizationService != null) {
            authorizationService.requireAuthorizedOperator();
        } else {
            CurrentUserContext.requireCurrentUserId();
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        int offset = safePage * safeSize;

        Long totalObj = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingestion_jobs", Long.class);
        long total = totalObj != null ? totalObj : 0L;
        if (total == 0L || offset >= total) {
            return new PageImpl<>(List.of(), PageRequest.of(safePage, safeSize), total);
        }

        List<IngestionJobSummary> rows = jdbcTemplate.query(
                """
                SELECT id, dataset_version_id, status, source_name, files_processed,
                       matches_ingested, matches_skipped, error_message, started_at, completed_at
                FROM ingestion_jobs
                ORDER BY started_at DESC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNum) -> mapIngestionJob(rs),
                safeSize,
                offset
        );
        return new PageImpl<>(rows, PageRequest.of(safePage, safeSize), total);
    }

    @Transactional(readOnly = true)
    public IngestionJobSummary getIngestionJob(UUID jobId) {
        if (authorizationService != null) {
            authorizationService.requireAuthorizedOperator();
        } else {
            CurrentUserContext.requireCurrentUserId();
        }
        List<IngestionJobSummary> rows = jdbcTemplate.query(
                """
                SELECT id, dataset_version_id, status, source_name, files_processed,
                       matches_ingested, matches_skipped, error_message, started_at, completed_at
                FROM ingestion_jobs
                WHERE id = ?
                """,
                (rs, rowNum) -> mapIngestionJob(rs),
                jobId
        );
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Ingestion job not found: " + jobId);
        }
        return rows.get(0);
    }

    private DatasetVersionSummary mapDatasetVersion(ResultSet rs) throws SQLException {
        Map<String, Object> coverage = parseCoverageJson(rs.getString("coverage_json"));
        return new DatasetVersionSummary(
                rs.getObject("id", UUID.class),
                rs.getString("version_tag"),
                rs.getString("source_name"),
                rs.getString("manifest_sha256"),
                rs.getInt("matches_count"),
                rs.getInt("ball_events_count"),
                rs.getInt("super_over_innings_count"),
                coverage,
                readInstant(rs, "created_at"),
                readIntField(coverage, "reconciledMatches"),
                readIntField(coverage, "preservedExcludedMatches"),
                readIntField(coverage, "unsupportedEventQuarantined"),
                readIntField(coverage, "criticalMismatches"),
                readIntField(coverage, "mlEligibleMatches")
        );
    }

    private static int readIntField(Map<String, Object> map, String key) {
        if (map == null) {
            return 0;
        }
        Object value = map.get(key);
        return value instanceof Number n ? n.intValue() : 0;
    }

    private static IngestionJobSummary mapIngestionJob(ResultSet rs) throws SQLException {
        return new IngestionJobSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("dataset_version_id", UUID.class),
                rs.getString("status"),
                rs.getString("source_name"),
                rs.getInt("files_processed"),
                rs.getInt("matches_ingested"),
                rs.getInt("matches_skipped"),
                rs.getString("error_message"),
                readInstant(rs, "started_at"),
                readInstant(rs, "completed_at")
        );
    }

    private Map<String, Object> parseCoverageJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(raw, MAP_TYPE);
            return parsed != null ? Collections.unmodifiableMap(parsed) : Collections.emptyMap();
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }

    private static Instant readInstant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime odt = rs.getObject(column, OffsetDateTime.class);
        return odt != null ? odt.toInstant() : null;
    }

    public record DatasetVersionSummary(
            UUID id,
            String versionTag,
            String sourceName,
            String manifestSha256,
            int matchesCount,
            int ballEventsCount,
            int superOverInningsCount,
            Map<String, Object> coverage,
            Instant createdAt,
            int reconciledMatches,
            int preservedExcludedMatches,
            int unsupportedEventQuarantined,
            int criticalMismatches,
            int mlEligibleMatches
    ) {
        public DatasetVersionSummary(
                UUID id,
                String versionTag,
                String sourceName,
                String manifestSha256,
                int matchesCount,
                int ballEventsCount,
                int superOverInningsCount,
                Map<String, Object> coverage,
                Instant createdAt
        ) {
            this(id, versionTag, sourceName, manifestSha256, matchesCount, ballEventsCount,
                    superOverInningsCount, coverage, createdAt, 0, 0, 0, 0, 0);
        }
    }

    public record IngestionJobSummary(
            UUID id,
            UUID datasetVersionId,
            String status,
            String sourceName,
            int filesProcessed,
            int matchesIngested,
            int matchesSkipped,
            String errorMessage,
            Instant startedAt,
            Instant completedAt
    ) {
    }
}
