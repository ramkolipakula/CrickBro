package com.crickbro.historical;

import com.crickbro.persistence.PlayerAliasEntity;
import com.crickbro.persistence.PlayerAliasRepository;
import com.crickbro.persistence.PlayerEntity;
import com.crickbro.persistence.PlayerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Service
public class PlayerDirectoryService {

    private static final Logger log = LoggerFactory.getLogger(PlayerDirectoryService.class);

    private final PlayerRepository playerRepository;
    private final PlayerAliasRepository playerAliasRepository;
    private final JdbcTemplate jdbcTemplate;

    public PlayerDirectoryService(
            PlayerRepository playerRepository,
            PlayerAliasRepository playerAliasRepository
    ) {
        this(playerRepository, playerAliasRepository, null);
    }

    @Autowired
    public PlayerDirectoryService(
            PlayerRepository playerRepository,
            PlayerAliasRepository playerAliasRepository,
            @Autowired(required = false) JdbcTemplate jdbcTemplate
    ) {
        this.playerRepository = playerRepository;
        this.playerAliasRepository = playerAliasRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public Map<String, UUID> registerMatchPlayers(
            Map<String, String> registryPeople,
            Set<String> observedNames
    ) {
        Map<String, UUID> resolved = new LinkedHashMap<>();
        Instant now = Instant.now();

        // Acquire advisory locks in deterministic sorted order to prevent concurrent insert races & deadlocks.
        acquirePlayerLocks(
                registryPeople != null ? registryPeople.values() : List.of(),
                collectLockNames(registryPeople, observedNames)
        );

        if (registryPeople != null) {
            for (Map.Entry<String, String> entry : registryPeople.entrySet()) {
                PlayerEntity player = upsertPlayer(entry.getKey(), entry.getValue(), "CRICSHEET_REGISTRY", now);
                if (player != null) {
                    resolved.put(entry.getKey(), player.getId());
                }
            }
        }

        if (observedNames != null) {
            for (String rawName : observedNames) {
                if (rawName == null || rawName.isBlank() || resolved.containsKey(rawName)) {
                    continue;
                }
                String personId = registryPeople != null ? registryPeople.get(rawName) : null;
                PlayerEntity player = upsertPlayer(rawName, personId, "CRICSHEET", now);
                if (player != null) {
                    resolved.put(rawName, player.getId());
                }
            }
        }
        return resolved;
    }

    private static List<String> collectLockNames(Map<String, String> registryPeople, Set<String> observedNames) {
        List<String> names = new ArrayList<>();
        if (registryPeople != null) {
            names.addAll(registryPeople.keySet());
        }
        if (observedNames != null) {
            names.addAll(observedNames);
        }
        return names;
    }

    private void acquirePlayerLocks(Iterable<String> registryIds, Iterable<String> rawNames) {
        if (jdbcTemplate == null) {
            return;
        }
        TreeSet<String> lockKeys = new TreeSet<>();
        if (registryIds != null) {
            for (String id : registryIds) {
                if (id != null && !id.isBlank()) {
                    lockKeys.add("CRICKBRO_PLAYER_ID:" + id.trim());
                }
            }
        }
        if (rawNames != null) {
            for (String rawName : rawNames) {
                if (rawName != null && !rawName.isBlank()) {
                    lockKeys.add("CRICKBRO_PLAYER_NAME:" + normalizeName(rawName));
                }
            }
        }
        for (String lockKey : lockKeys) {
            jdbcTemplate.query(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                    rs -> {},
                    lockKey
            );
        }
    }

    @Transactional
    public PlayerEntity upsertPlayer(String rawName, String cricsheetPersonId, String source, Instant now) {
        String cleanName = rawName.trim();
        String norm = normalizeName(cleanName);

        // Enforce advisory locks even when upsertPlayer is invoked directly outside registerMatchPlayers
        acquirePlayerLocks(
                cricsheetPersonId != null && !cricsheetPersonId.isBlank() ? List.of(cricsheetPersonId) : List.of(),
                List.of(cleanName)
        );

        if (cricsheetPersonId != null && !cricsheetPersonId.isBlank()) {
            String cleanId = cricsheetPersonId.trim();
            Optional<PlayerEntity> byId = playerRepository.findByCricsheetPersonId(cleanId);
            if (byId.isPresent()) {
                PlayerEntity existing = byId.get();
                ensureAlias(existing.getId(), cleanName, norm, source, now);
                return existing;
            }
            // Refuse to silently bind a registry ID onto an existing unlinked player solely by matching name
            // (prevents corrupting an earlier homonymous player's history without registry evidence).
            List<PlayerEntity> byNorm = playerRepository.findByNormalizedName(norm);
            if (!byNorm.isEmpty()) {
                log.warn("Creating distinct player for '{}' (cricsheet_person_id={}) instead of merging into {} existing homonymous row(s)",
                        cleanName, cleanId, byNorm.size());
            }
            PlayerEntity created = new PlayerEntity(
                    UUID.randomUUID(),
                    cleanId,
                    cleanName,
                    cleanName,
                    norm,
                    null,
                    now,
                    now
            );
            playerRepository.save(created);
            ensureAlias(created.getId(), cleanName, norm, source, now);
            return created;
        }

        // Without a Cricsheet registry ID, refuse to guess/merge across ambiguous homonyms.
        Set<UUID> matchedIds = new LinkedHashSet<>();
        for (PlayerAliasEntity alias : playerAliasRepository.findByNormalizedAlias(norm)) {
            matchedIds.add(alias.getPlayerId());
        }
        for (PlayerEntity candidate : playerRepository.findByNormalizedName(norm)) {
            matchedIds.add(candidate.getId());
        }
        if (matchedIds.size() > 1) {
            log.warn("Ambiguous player name '{}' without cricsheet_person_id matched {} distinct players; leaving player FK null",
                    cleanName, matchedIds.size());
            return null;
        }
        if (matchedIds.size() == 1) {
            Optional<PlayerEntity> found = playerRepository.findById(matchedIds.iterator().next());
            if (found.isPresent()) {
                ensureAlias(found.get().getId(), cleanName, norm, source, now);
                return found.get();
            }
        }

        PlayerEntity created = new PlayerEntity(
                UUID.randomUUID(),
                null,
                cleanName,
                cleanName,
                norm,
                null,
                now,
                now
        );
        playerRepository.save(created);
        ensureAlias(created.getId(), cleanName, norm, source, now);
        return created;
    }

    @Transactional(readOnly = true)
    public List<PlayerCandidate> searchPlayers(String query) {
        return searchPlayers(query, 0, 25).getContent();
    }

    @Transactional(readOnly = true)
    public Page<PlayerCandidate> searchPlayers(String query, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        PageRequest pageable = PageRequest.of(safePage, safeSize);
        if (query == null || query.isBlank()) {
            return playerRepository.findAllByOrderByDisplayNameAsc(pageable)
                    .map(p -> new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId()));
        }
        String norm = normalizeName(query);
        String[] tokens = norm.split("\\s+");
        String firstInitial = tokens.length >= 2 && !tokens[0].isEmpty() ? tokens[0].substring(0, 1) : "";
        String surname = tokens.length >= 2 ? tokens[tokens.length - 1] : "";
        return playerRepository.searchByNameOrAliasPaged(norm, firstInitial, surname, pageable)
                .map(p -> new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId()));
    }

    /**
     * Resolves a user query (e.g., "V Kohli" or "Virat Kohli") into exact player IDs or candidate names.
     */
    @Transactional(readOnly = true)
    public ResolutionResult resolvePlayer(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return new ResolutionResult(null, List.of(), List.of());
        }
        String norm = normalizeName(rawQuery);

        // 1. Exact alias or canonical match
        Set<UUID> exactIds = new LinkedHashSet<>();
        for (PlayerAliasEntity alias : playerAliasRepository.findByNormalizedAlias(norm)) {
            exactIds.add(alias.getPlayerId());
        }
        for (PlayerEntity p : playerRepository.findByNormalizedName(norm)) {
            exactIds.add(p.getId());
        }
        if (exactIds.size() == 1) {
            PlayerEntity p = playerRepository.findById(exactIds.iterator().next()).orElseThrow();
            return new ResolutionResult(
                    new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId()),
                    List.of(p.getCanonicalName()),
                    List.of()
            );
        }
        if (exactIds.size() > 1) {
            List<PlayerCandidate> amb = playerRepository.findAllById(exactIds).stream()
                    .map(p -> new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId()))
                    .toList();
            return new ResolutionResult(null, List.of(), amb);
        }

        // 2. Initial + surname resolution (e.g., "Virat Kohli" -> "V Kohli", "Jasprit Bumrah" -> "JJ Bumrah")
        List<PlayerCandidate> candidates = searchPlayers(rawQuery);
        if (candidates.size() == 1) {
            PlayerCandidate only = candidates.get(0);
            return new ResolutionResult(only, List.of(only.canonicalName()), List.of());
        }
        if (candidates.size() > 1) {
            return new ResolutionResult(null, List.of(), candidates);
        }

        // Fallback: return raw trimmed name so direct ball_events string match can still check
        return new ResolutionResult(null, List.of(rawQuery.trim()), List.of());
    }

    private void ensureAlias(UUID playerId, String rawAlias, String normAlias, String source, Instant now) {
        if (playerAliasRepository.findByPlayerIdAndNormalizedAlias(playerId, normAlias).isEmpty()) {
            playerAliasRepository.save(new PlayerAliasEntity(
                    UUID.randomUUID(), playerId, rawAlias, normAlias, source, now));
        }
    }

    public static String normalizeName(String raw) {
        if (raw == null) return "";
        return raw.trim()
                .replace(".", " ")
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    public record PlayerCandidate(UUID playerId, String canonicalName, String displayName, String cricsheetPersonId) {
    }

    public record ResolutionResult(
            PlayerCandidate resolved,
            List<String> matchedNames,
            List<PlayerCandidate> ambiguousCandidates
    ) {
    }
}
