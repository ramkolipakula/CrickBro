package com.crickbro.historical.offline;

import com.crickbro.historical.offline.OfflineArchiveHarness.RunMetadata;
import com.crickbro.historical.offline.OfflineArchiveHarness.ValidationResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;

/**
 * Standalone offline CLI entry point for Phase 24-C/D archive validation.
 * Reads local filesystem ZIP inputs only; never performs network calls or database writes.
 *
 * <p>Usage: {@code java ... com.crickbro.historical.offline.OfflineArchiveHarnessCli --archive <path.zip> --out-dir <dir> [--source-commit <sha>]}
 */
public final class OfflineArchiveHarnessCli {

    private OfflineArchiveHarnessCli() {
    }

    public static void main(String[] args) throws IOException {
        Path archivePath = null;
        Path outDir = null;
        String sourceCommit = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--archive" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("Missing value for --archive");
                    }
                    String raw = args[++i];
                    rejectRemoteScheme(raw);
                    archivePath = Path.of(raw);
                }
                case "--out-dir" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("Missing value for --out-dir");
                    }
                    String raw = args[++i];
                    rejectRemoteScheme(raw);
                    outDir = Path.of(raw);
                }
                case "--source-commit" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("Missing value for --source-commit");
                    }
                    sourceCommit = args[++i].trim();
                }
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }
        if (archivePath == null || outDir == null) {
            throw new IllegalArgumentException("Required arguments: --archive <path.zip> --out-dir <dir> [--source-commit <sha>]");
        }

        String cliCommand = "OfflineArchiveHarnessCli " + String.join(" ", args);
        RunMetadata runMetadata = RunMetadata.forCli(
                sourceCommit != null && !sourceCommit.isBlank() ? sourceCommit : "unknown",
                cliCommand,
                Instant.now().toString()
        );

        OfflineArchiveHarness harness = new OfflineArchiveHarness();
        ValidationResult result = harness.validateArchive(archivePath, runMetadata);
        Files.createDirectories(outDir);
        Files.writeString(outDir.resolve("manifest.json"), result.manifestJson(), StandardCharsets.UTF_8);
        Files.writeString(outDir.resolve("quality_report.json"), result.reportJson(), StandardCharsets.UTF_8);

        System.out.println("Archive: " + result.manifest().archiveName()
                + " | Schema: " + result.manifest().schemaVersion()
                + " | Status: " + result.manifest().archiveStatus()
                + " | Entries: " + result.manifest().entryCount()
                + " | Eligible: " + result.report().overallEligibleMatches()
                + " | Reconciliation Rate: " + result.report().overallReconciliationRate()
                + " | DetHash: " + result.report().deterministicContentSha256()
                + " | Decision: " + result.report().phase24dApprovalSummary().decision());
    }

    private static void rejectRemoteScheme(String value) {
        String lower = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("ftp://") || lower.startsWith("jdbc:")
                || lower.startsWith("file://")) {
            throw new IllegalArgumentException("Offline harness accepts local filesystem paths only: " + value);
        }
    }
}
