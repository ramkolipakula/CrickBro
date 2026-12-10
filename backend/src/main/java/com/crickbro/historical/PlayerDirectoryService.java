package com.crickbro.historical;

import com.crickbro.persistence.PlayerAliasEntity;
import com.crickbro.persistence.PlayerAliasRepository;
import com.crickbro.persistence.PlayerEntity;
import com.crickbro.persistence.PlayerRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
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
import java.util.UUID;

@Service
public class PlayerDirectoryService {

    private final PlayerRepository playerRepository;
    private final PlayerAliasRepository playerAliasRepository;

    public PlayerDirectoryService(
            PlayerRepository playerRepository,
            PlayerAliasRepository playerAliasRepository
    ) {
        this.playerRepository = playerRepository;
        this.playerAliasRepository = playerAliasRepository;
    }

    @Transactional
    public Map<String, UUID> registerMatchPlayers(
            Map<String, String> registryPeople,
            Set<String> observedNames
    ) {
        Map<String, UUID> resolved = new LinkedHashMap<>();
        Instant now = Instant.now();

        if (registryPeople != null) {
            for (Map.Entry<String, String> entry : registryPeople.entrySet()) {
                PlayerEntity player = upsertPlayer(entry.getKey(), entry.getValue(), "CRICSHEET_REGISTRY", now);
                resolved.put(entry.getKey(), player.getId());
            }
        }

        if (observedNames != null) {
            for (String rawName : observedNames) {
                if (rawName == null || rawName.isBlank() || resolved.containsKey(rawName)) {
                    continue;
                }
                String personId = registryPeople != null ? registryPeople.get(rawName) : null;
                PlayerEntity player = upsertPlayer(rawName, personId, "CRICSHEET", now);
                resolved.put(rawName, player.getId());
            }
        }
        return resolved;
    }

    @Transactional
    public PlayerEntity upsertPlayer(String rawName, String cricsheetPersonId, String source, Instant now) {
        String cleanName = rawName.trim();
        String norm = normalizeName(cleanName);

        if (cricsheetPersonId != null && !cricsheetPersonId.isBlank()) {
            Optional<PlayerEntity> byId = playerRepository.findByCricsheetPersonId(cricsheetPersonId.trim());
            if (byId.isPresent()) {
                PlayerEntity existing = byId.get();
                ensureAlias(existing.getId(), cleanName, norm, source, now);
                return existing;
            }
            List<PlayerEntity> byNorm = playerRepository.findByNormalizedName(norm);
            if (byNorm.size() == 1 && byNorm.get(0).getCricsheetPersonId() == null) {
                PlayerEntity unlinked = byNorm.get(0);
                unlinked.setCricsheetPersonId(cricsheetPersonId.trim());
                unlinked.setUpdatedAt(now);
                playerRepository.save(unlinked);
                ensureAlias(unlinked.getId(), cleanName, norm, source, now);
                return unlinked;
            }
            PlayerEntity created = new PlayerEntity(
                    UUID.randomUUID(),
                    cricsheetPersonId.trim(),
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

        List<PlayerAliasEntity> aliasMatches = playerAliasRepository.findByNormalizedAlias(norm);
        if (!aliasMatches.isEmpty()) {
            Optional<PlayerEntity> found = playerRepository.findById(aliasMatches.get(0).getPlayerId());
            if (found.isPresent()) {
                return found.get();
            }
        }

        List<PlayerEntity> nameMatches = playerRepository.findByNormalizedName(norm);
        if (!nameMatches.isEmpty()) {
            PlayerEntity found = nameMatches.get(0);
            ensureAlias(found.getId(), cleanName, norm, source, now);
            return found;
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
        Map<UUID, PlayerCandidate> byId = new LinkedHashMap<>();
        for (PlayerEntity p : playerRepository.searchByName(norm)) {
            byId.put(p.getId(), new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId()));
        }
        for (PlayerAliasEntity a : playerAliasRepository.findByNormalizedAliasContaining(norm)) {
            playerRepository.findById(a.getPlayerId()).ifPresent(p ->
                    byId.putIfAbsent(p.getId(), new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId())));
        }
        // Also support full-name lookup against Cricsheet initial+surname (e.g. "Virat Kohli" -> "V Kohli")
        String[] tokens = norm.split("\\s+");
        if (tokens.length >= 2) {
            String firstInitial = tokens[0].substring(0, 1);
            String lastName = tokens[tokens.length - 1];
            for (PlayerEntity p : playerRepository.searchByName(lastName)) {
                String[] pTokens = p.getNormalizedName().split("\\s+");
                if (pTokens.length >= 2
                        && pTokens[pTokens.length - 1].equals(lastName)
                        && pTokens[0].startsWith(firstInitial)) {
                    byId.putIfAbsent(p.getId(), new PlayerCandidate(p.getId(), p.getCanonicalName(), p.getDisplayName(), p.getCricsheetPersonId()));
                }
            }
        }
        List<PlayerCandidate> all = List.copyOf(byId.values());
        int fromIndex = Math.min(safePage * safeSize, all.size());
        int toIndex = Math.min(fromIndex + safeSize, all.size());
        return new PageImpl<>(all.subList(fromIndex, toIndex), pageable, all.size());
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
