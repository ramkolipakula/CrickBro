package com.crickbro.historical.offline;

import com.crickbro.historical.offline.OfflineArchiveHarness.Limits;
import com.crickbro.historical.offline.OfflineArchiveHarness.ValidationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OfflineArchiveHarnessTest {

    @TempDir
    Path tempDir;

    private static Path writeZip(Path path, List<Map.Entry<String, String>> entries) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(path), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : entries) {
                ZipEntry ze = new ZipEntry(e.getKey());
                zos.putNextEntry(ze);
                if (e.getValue() != null) {
                    zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                }
                zos.closeEntry();
            }
        }
        return path;
    }

    private static String validOneOverJson(
            String matchType,
            String teamType,
            String gender,
            String eventName,
            String teamA,
            String teamB,
            int matchNumber,
            int ballsPerOver,
            String extraInfo,
            String extraInn1,
            String venue
    ) {
        return """
                {
                  "meta": { "data_version": "1.1.0", "created": "2025-04-01", "revision": 1 },
                  "info": {
                    "balls_per_over": %d,
                    "dates": ["2025-04-01"],
                    "event": { "name": "%s", "match_number": %d },
                    "gender": "%s",
                    "match_type": "%s",
                    "outcome": { "winner": "%s", "by": { "runs": 4 } },
                    "overs": 1,
                    "season": "2025",
                    "team_type": "%s",
                    "teams": ["%s", "%s"],
                    "toss": { "decision": "bat", "winner": "%s" },
                    "venue": "%s"%s
                  },
                  "innings": [
                    {
                      "team": "%s"%s,
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]
                      }]
                    },
                    {
                      "team": "%s",
                      "target": { "overs": 1, "runs": 5 },
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]
                      }]
                    }
                  ]
                }
                """.formatted(
                ballsPerOver, eventName, matchNumber, gender, matchType, teamA, teamType,
                teamA, teamB, teamA, venue, extraInfo, teamA, extraInn1, teamB
        );
    }

    @Test
    void rejectsCorruptAndTruncatedZipArchives() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();

        Path notZip = tempDir.resolve("corrupt.zip");
        Files.writeString(notZip, "definitely not a zip file", StandardCharsets.UTF_8);
        ValidationResult res1 = harness.validateArchive(notZip);
        assertThat(res1.manifest().archiveStatus()).isEqualTo("INVALID_ZIP");
        assertThat(res1.manifest().archiveSha256()).hasSize(64);
        assertThat(res1.report().phase24dApprovalSummary().decision()).isEqualTo("BLOCKED");

        // Truncated real ZIP
        Path fullZip = writeZip(tempDir.resolve("full.zip"), List.of(Map.entry("1001.json", "{\"info\":{}}")));
        byte[] all = Files.readAllBytes(fullZip);
        Path truncated = tempDir.resolve("truncated.zip");
        byte[] cut = new byte[Math.max(8, all.length / 2)];
        System.arraycopy(all, 0, cut, 0, cut.length);
        Files.write(truncated, cut);
        ValidationResult res2 = harness.validateArchive(truncated);
        assertThat(res2.manifest().archiveStatus()).isEqualTo("INVALID_ZIP");
        assertThat(res2.report().phase24dApprovalSummary().decision()).isEqualTo("BLOCKED");
    }

    @Test
    void rejectsZipPathTraversalEntries() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();
        for (String badPath : List.of("../evil.json", "/abs/evil.json", "C:\\evil.json", "sub\\evil.json")) {
            Path z = writeZip(tempDir.resolve("trav-" + Math.abs(badPath.hashCode()) + ".zip"),
                    List.of(Map.entry(badPath, "{}")));
            ValidationResult res = harness.validateArchive(z);
            assertThat(res.manifest().archiveStatus()).isEqualTo("INVALID_ZIP");
            assertThat(res.report().phase24dApprovalSummary().decision()).isEqualTo("BLOCKED");
        }
    }

    @Test
    void rejectsOversizedEntryAndCumulativeDecompressedSize() throws Exception {
        String bigJson = "{\"pad\":\"" + "x".repeat(2048) + "\"}";
        Path z = writeZip(tempDir.resolve("big.zip"), List.of(Map.entry("1001.json", bigJson)));
        OfflineArchiveHarness tightEntry = new OfflineArchiveHarness(new Limits(1024 * 1024, 512, 1024 * 1024, 100, 100.0));
        ValidationResult r1 = tightEntry.validateArchive(z);
        assertThat(r1.manifest().archiveStatus()).isEqualTo("INVALID_ZIP");
        assertThat(r1.manifest().archiveErrors()).anyMatch(e -> e.contains("maxEntryBytes"));

        OfflineArchiveHarness tightCum = new OfflineArchiveHarness(new Limits(1024 * 1024, 10_000, 512, 100, 100.0));
        ValidationResult r2 = tightCum.validateArchive(z);
        assertThat(r2.manifest().archiveStatus()).isEqualTo("INVALID_ZIP");
        assertThat(r2.manifest().archiveErrors()).anyMatch(e -> e.contains("maxCumulativeDecompressedBytes"));
    }

    @Test
    void handlesEmptyArchiveAndReadmeOnlyArchiveWithoutDivisionByZero() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();

        Path emptyZip = writeZip(tempDir.resolve("empty.zip"), List.of());
        ValidationResult r1 = harness.validateArchive(emptyZip);
        assertThat(r1.manifest().archiveStatus()).isEqualTo("EMPTY");
        assertThat(r1.manifest().entryCount()).isZero();
        assertThat(r1.report().overallReconciliationRate()).isNull();
        assertThat(r1.report().phase24dApprovalSummary().decision()).isEqualTo("BLOCKED");

        Path readmeOnly = writeZip(tempDir.resolve("readme.zip"), List.of(Map.entry("README.txt", "Cricsheet readme")));
        ValidationResult r2 = harness.validateArchive(readmeOnly);
        assertThat(r2.manifest().archiveStatus()).isEqualTo("EMPTY");
        assertThat(r2.manifest().nonJsonEntryCount()).isEqualTo(1);
        assertThat(r2.report().overallReconciliationRate()).isNull();
    }

    @Test
    void detectsInvalidJsonMissingMetadataDuplicateFilenamesAndCanonicalIdentityConflicts() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();
        String ok = validOneOverJson("T20", "club", "male", "Indian Premier League", "MI", "CSK", 1, 6, "", "", "Wankhede");
        String okMod = validOneOverJson("T20", "club", "male", "Indian Premier League", "MI", "CSK", 1, 6, "", "", "Modified Ground");
        String tenX = validOneOverJson("T20", "club", "male", "Indian Premier League", "KKR", "SRH", 2, 6, "", "", "Eden");

        Path z = writeZip(tempDir.resolve("dups-and-errors.zip"), List.of(
                Map.entry("1082591_v2.json", ok),
                Map.entry("1082591.json", okMod),
                Map.entry("10825910.json", tenX),
                Map.entry("10825910.JSON", tenX),
                Map.entry("broken.json", "{not-json"),
                Map.entry("no_info.json", "{\"meta\":{}}"),
                Map.entry("bad_teams.json", "{\"info\":{\"match_type\":\"T20\",\"teams\":[\"OnlyOne\"]},\"innings\":[]}")
        ));

        ValidationResult res = harness.validateArchive(z);
        assertThat(res.manifest().archiveStatus()).isEqualTo("VALID");
        assertThat(res.manifest().entryCount()).isEqualTo(7);
        assertThat(res.report().duplicateIdentityReport()).hasSize(2);
        assertThat(res.report().duplicateIdentityReport())
                .anyMatch(d -> d.kind().equals("CHANGED_PAYLOAD_CONFLICT") && d.hashConflict())
                .anyMatch(d -> d.kind().equals("FILENAME_DUPLICATE") && !d.hashConflict());
        assertThat(res.report().datasetEligibilityReport().reconciledMatches()).isEqualTo(2);
        assertThat(res.report().datasetEligibilityReport().duplicateRecords()).isEqualTo(2);
        assertThat(res.report().datasetEligibilityReport().unsupportedEventQuarantined()).isEqualTo(3);
        assertThat(res.report().datasetEligibilityReport().mlEligibleMatches()).isEqualTo(2);
        // Denominator = reconciled (2) + unsupported (3) + critical (0) = 5 -> 0.4
        assertThat(res.report().overallEligibleMatches()).isEqualTo(5);
        assertThat(res.report().overallReconciliationRate()).isEqualTo(0.4d);
        assertThat(res.report().phase24dApprovalSummary().decision()).isEqualTo("REVIEW_REQUIRED");
    }

    @Test
    void computesAccurateReconciliationRatesExcludingExcludedAndDuplicateRecordsAndReportsUnsupportedEvents() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();
        String iplOk = validOneOverJson("T20", "club", "male", "Indian Premier League", "RCB", "DC", 10, 6, "", "", "Chinnaswamy");
        String womens = validOneOverJson("T20", "international", "female", "Women's T20I", "IND", "AUS", 11, 6, "", "", "DY Patil");
        String bbl = validOneOverJson("T20", "club", "male", "Big Bash League", "SIX", "SCO", 12, 6, "", "", "SCG");
        String fiveBall = validOneOverJson("T20", "club", "male", "Indian Premier League", "RR", "PBKS", 13, 5, "", "", "Jaipur");
        String dl = validOneOverJson("ODI", "international", "male", "Bilateral ODI", "IND", "ENG", 14, 6, "", "", "Lords")
                .replace("\"outcome\": { \"winner\": \"IND\", \"by\": { \"runs\": 4 } }",
                        "\"outcome\": { \"winner\": \"IND\", \"method\": \"D/L\", \"by\": { \"runs\": 4 } }");
        String missingInfo = validOneOverJson("T20", "international", "male", "T20I Series", "NZ", "SA", 15, 6,
                ", \"missing\": { \"powerplays\": [\"all\"] }", "", "Auckland");
        String innPenalty = validOneOverJson("T20", "club", "male", "Indian Premier League", "GT", "LSG", 16, 6,
                "", ", \"penalty_runs\": { \"pre\": 5 }", "Ahmedabad");
        String missingDate = validOneOverJson("T20", "club", "male", "Indian Premier League", "CSK", "MI", 17, 6, "", "", "Chepauk")
                .replace("\"dates\": [\"2025-04-01\"],", "");

        Path z = writeZip(tempDir.resolve("mixed.zip"), List.of(
                Map.entry("10001.json", iplOk),
                Map.entry("10002.json", womens),
                Map.entry("10003.json", bbl),
                Map.entry("10004.json", fiveBall),
                Map.entry("10005.json", dl),
                Map.entry("10006.json", missingInfo),
                Map.entry("10007.json", innPenalty),
                Map.entry("10008.json", missingDate)
        ));

        ValidationResult res = harness.validateArchive(z);
        // 1 reconciled (IPL), 2 excluded (WOMENS, T20_DOMESTIC), 5 unsupported (5-ball, D/L, info.missing, penalty_runs, missing date)
        assertThat(res.report().datasetEligibilityReport().reconciledMatches()).isEqualTo(1);
        assertThat(res.report().datasetEligibilityReport().excludedRecords()).isEqualTo(2);
        assertThat(res.report().datasetEligibilityReport().unsupportedEventQuarantined()).isEqualTo(5);
        assertThat(res.report().overallEligibleMatches()).isEqualTo(6);
        assertThat(res.report().overallReconciliationRate()).isEqualTo(0.166667d);
        assertThat(res.report().formatMetrics().get("IPL").reconciliationRate()).isEqualTo(0.25d);
        assertThat(res.report().formatMetrics().get("WOMENS").reconciliationRate()).isNull();
        assertThat(res.report().unsupportedEventCounts()).containsKeys(
                "NON_SIX_BALL_OVERS", "DL_OR_ADJUSTED_METHOD", "INFO_MISSING", "PENALTY_RUNS", "MISSING_OR_INVALID_DATE"
        );
    }

    @Test
    void manifestAndReportAreDeterministicAcrossEntryOrderingAndRepeatedRunsAndCliRejectsRemoteUrls() throws Exception {
        String m1 = validOneOverJson("T20", "club", "male", "Indian Premier League", "A", "B", 1, 6, "", "", "V1");
        String m2 = validOneOverJson("ODI", "international", "male", "ODI Cup", "C", "D", 2, 6, "", "", "V2");

        Path zForward = writeZip(tempDir.resolve("same.zip"), List.of(
                Map.entry("2001.json", m1),
                Map.entry("2002.json", m2),
                Map.entry("README.txt", "info")
        ));
        Path zReverse = writeZip(tempDir.resolve("rev.zip"), List.of(
                Map.entry("README.txt", "info"),
                Map.entry("2002.json", m2),
                Map.entry("2001.json", m1)
        ));

        OfflineArchiveHarness harness = new OfflineArchiveHarness();
        ValidationResult r1 = harness.validateArchive(zForward);
        ValidationResult r2 = harness.validateArchive(zForward);
        assertThat(r1.manifestJson()).isEqualTo(r2.manifestJson());
        assertThat(r1.reportJson()).isEqualTo(r2.reportJson());

        // Entries array must be identical regardless of physical ZIP ordering
        ValidationResult rRev = harness.validateArchive(zReverse);
        assertThat(r1.manifest().entries()).isEqualTo(rRev.manifest().entries());
        assertThat(r1.report().formatMetrics()).isEqualTo(rRev.report().formatMetrics());
        assertThat(r1.report().phase24dApprovalSummary().decision()).isEqualTo("READY_FOR_PHASE_24D_REVIEW");

        // CLI writes deterministic artifacts and rejects remote URLs
        Path outDir = tempDir.resolve("cli-out");
        OfflineArchiveHarnessCli.main(new String[]{"--archive", zForward.toString(), "--out-dir", outDir.toString()});
        assertThat(Files.readString(outDir.resolve("manifest.json"), StandardCharsets.UTF_8)).isEqualTo(r1.manifestJson());
        assertThat(Files.readString(outDir.resolve("quality_report.json"), StandardCharsets.UTF_8)).isEqualTo(r1.reportJson());

        assertThatThrownBy(() -> OfflineArchiveHarnessCli.main(
                new String[]{"--archive", "https://cricsheet.org/downloads/ipl_json.zip", "--out-dir", outDir.toString()}
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("local filesystem paths only");

        assertThatThrownBy(() -> OfflineArchiveHarnessCli.main(
                new String[]{"--archive", "file:///tmp/ipl_json.zip", "--out-dir", outDir.toString()}
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("local filesystem paths only");

        // No machine-specific temp directory paths or wall-clock timestamps leak into output JSON
        assertThat(r1.manifestJson()).doesNotContain(tempDir.toString());
        assertThat(r1.reportJson()).doesNotContain(tempDir.toString());
    }

    @Test
    void rejectsEncryptedUnsupportedMethodMalformedUtf8FilenameZipBombAndInvalidLimits() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();

        // 1. Encrypted ZIP flag (bit 0) set in local file header and central directory
        Path encZip = writeZip(tempDir.resolve("enc.zip"), List.of(Map.entry("1.json", "{}")));
        byte[] encBytes = Files.readAllBytes(encZip);
        encBytes[6] |= 0x01; // LFH general-purpose bit flag low byte
        int cdIdx = indexOfSignature(encBytes, new byte[]{0x50, 0x4B, 0x01, 0x02});
        assertThat(cdIdx).isGreaterThan(0);
        encBytes[cdIdx + 8] |= 0x01; // CD general-purpose bit flag low byte
        Files.write(encZip, encBytes);
        assertThat(harness.validateArchive(encZip).manifest().archiveStatus()).isEqualTo("INVALID_ZIP");

        // 2. Unsupported compression method (12 = BZIP2) in LFH + CD
        Path methZip = writeZip(tempDir.resolve("bzip2.zip"), List.of(Map.entry("1.json", "{}")));
        byte[] methBytes = Files.readAllBytes(methZip);
        methBytes[8] = 12;
        methBytes[9] = 0;
        int cdIdx2 = indexOfSignature(methBytes, new byte[]{0x50, 0x4B, 0x01, 0x02});
        assertThat(cdIdx2).isGreaterThan(0);
        methBytes[cdIdx2 + 10] = 12;
        methBytes[cdIdx2 + 11] = 0;
        Files.write(methZip, methBytes);
        assertThat(harness.validateArchive(methZip).manifest().archiveStatus()).isEqualTo("INVALID_ZIP");

        // 3. Extreme compression ratio (zip bomb: 200 KiB repetitive JSON)
        String bombJson = "{\"pad\":\"" + "A".repeat(200 * 1024) + "\"}";
        Path bombZip = writeZip(tempDir.resolve("bomb.zip"), List.of(Map.entry("bomb.json", bombJson)));
        ValidationResult bombRes = harness.validateArchive(bombZip);
        assertThat(bombRes.manifest().archiveStatus()).isEqualTo("INVALID_ZIP");
        assertThat(bombRes.manifest().archiveErrors()).anyMatch(e -> e.contains("compression ratio"));

        // 4. Malformed UTF-8 bytes in entry filename (not flagged as CP437; UTF-8 flag bit 11 set)
        Path badNameZip = writeZip(tempDir.resolve("badname.zip"), List.of(Map.entry("ab.json", "{}")));
        byte[] bnBytes = Files.readAllBytes(badNameZip);
        bnBytes[7] |= 0x08; // UTF-8 bit 11 in LFH
        bnBytes[30] = (byte) 0xFF;
        bnBytes[31] = (byte) 0xFE;
        int cdIdx3 = indexOfSignature(bnBytes, new byte[]{0x50, 0x4B, 0x01, 0x02});
        assertThat(cdIdx3).isGreaterThan(0);
        bnBytes[cdIdx3 + 9] |= 0x08; // UTF-8 bit 11 in CD
        bnBytes[cdIdx3 + 46] = (byte) 0xFF;
        bnBytes[cdIdx3 + 47] = (byte) 0xFE;
        Files.write(badNameZip, bnBytes);
        assertThat(harness.validateArchive(badNameZip).manifest().archiveStatus()).isEqualTo("INVALID_ZIP");

        // 5. Overflow / invalid Limits rejected fail-closed
        assertThatThrownBy(() -> new Limits(1024, Long.MAX_VALUE, 1024, 10, 100.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limits(1024, 1024, 1024, 0, 100.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limits(1024, 1024, 1024, 10, Double.NaN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limits(1024, 1024, 1024, 10, 0.5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void safelyIgnoresNestedZipDetectsUnicodeNfcNfdCollisionAndPreservesAccountingInvariants() throws Exception {
        OfflineArchiveHarness harness = new OfflineArchiveHarness();
        String innerZipPath = tempDir.resolve("inner.zip").toString();
        Path innerZip = writeZip(Path.of(innerZipPath), List.of(Map.entry("nested_match.json", "{}")));
        String ok = validOneOverJson("T20", "club", "male", "Indian Premier League", "MI", "CSK", 1, 6, "", "", "Wankhede");
        String okConflict = validOneOverJson("T20", "club", "male", "Indian Premier League", "MI", "CSK", 1, 6, "", "", "Conflict Ground");

        // Build outer ZIP containing a nested .zip entry + NFC/NFD colliding JSON filenames + canonical conflict
        Path outerZip = tempDir.resolve("nested-unicode.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outerZip), StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("nested.zip"));
            zos.write(Files.readAllBytes(innerZip));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("match_\u00E9.json")); // NFC
            zos.write(ok.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("match_e\u0301.json")); // NFD
            zos.write(okConflict.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        ValidationResult res = harness.validateArchive(outerZip);
        assertThat(res.manifest().archiveStatus()).isEqualTo("VALID");
        assertThat(res.manifest().nonJsonEntryCount()).isEqualTo(1); // nested.zip never extracted
        assertThat(res.manifest().entryCount()).isEqualTo(2);
        var elig = res.report().datasetEligibilityReport();
        assertThat(elig.totalArchiveEntries()).isEqualTo(
                elig.reconciledMatches() + elig.excludedRecords() + elig.duplicateRecords()
                        + elig.unsupportedEventQuarantined() + elig.criticalMismatches()
        );
        assertThat(elig.reconciledMatches()).isEqualTo(1);
        assertThat(elig.duplicateRecords()).isEqualTo(1);
        assertThat(res.report().overallReconciliationRate()).isEqualTo(1.0d);
        // Changed-payload conflict MUST prevent READY_FOR_PHASE_24D_REVIEW even at 1.0 rate
        assertThat(res.report().phase24dApprovalSummary().decision()).isEqualTo("REVIEW_REQUIRED");
        assertThat(res.report().duplicateIdentityReport())
                .anyMatch(d -> d.kind().equals("CHANGED_PAYLOAD_CONFLICT") && d.hashConflict());

        // All-excluded archive has null overall rate and BLOCKED approval
        String womens = validOneOverJson("T20", "international", "female", "Women's T20I", "IND", "AUS", 2, 6, "", "", "DY Patil");
        Path exclOnly = writeZip(tempDir.resolve("excl-only.zip"), List.of(Map.entry("5001.json", womens)));
        ValidationResult exclRes = harness.validateArchive(exclOnly);
        assertThat(exclRes.report().overallEligibleMatches()).isZero();
        assertThat(exclRes.report().overallReconciliationRate()).isNull();
        assertThat(exclRes.report().phase24dApprovalSummary().decision()).isEqualTo("BLOCKED");
    }

    private static int indexOfSignature(byte[] data, byte[] sig) {
        outer:
        for (int i = 0; i <= data.length - sig.length; i++) {
            for (int j = 0; j < sig.length; j++) {
                if (data[i + j] != sig[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
