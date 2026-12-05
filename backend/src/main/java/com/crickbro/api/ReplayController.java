package com.crickbro.api;

import com.crickbro.api.dto.ReplayDtos.ImportCricsheetRequest;
import com.crickbro.api.dto.ReplayDtos.ReplayControlRequest;
import com.crickbro.api.dto.ReplayDtos.ReplayStatusResponse;
import com.crickbro.service.ReplayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Replay", description = "Historical Cricsheet T20 match import and replay controls")
public class ReplayController {

    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;

    private final ReplayService replayService;

    public ReplayController(ReplayService replayService) {
        this.replayService = replayService;
    }

    @PostMapping("/replays/import")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Import a historical T20 match from Cricsheet JSON payload")
    public ReplayStatusResponse importCricsheetJson(@Valid @RequestBody ImportCricsheetRequest request) {
        return replayService.importCricsheetMatch(request);
    }

    @PostMapping(value = "/replays/import/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload and import a Cricsheet JSON file")
    public ReplayStatusResponse importCricsheetFile(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded Cricsheet file is empty");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Uploaded Cricsheet file exceeds maximum size of 5MB");
        }
        String content = new String(file.getBytes(), StandardCharsets.UTF_8);
        String fileName = sanitizeFilename(file.getOriginalFilename());
        return replayService.importCricsheetMatch(new ImportCricsheetRequest(fileName, content));
    }

    private static String sanitizeFilename(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "cricsheet.json";
        }
        String baseName = Paths.get(rawName.replace('\\', '/')).getFileName().toString();
        String cleaned = baseName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return cleaned.isBlank() ? "cricsheet.json" : cleaned.substring(0, Math.min(cleaned.length(), 120));
    }

    @PostMapping("/matches/{matchId}/replay")
    @Operation(summary = "Control or execute historical replay (STEP, FAST, FULL, DETERMINISTIC)")
    public ReplayStatusResponse controlReplay(
            @PathVariable UUID matchId,
            @Valid @RequestBody(required = false) ReplayControlRequest request
    ) {
        ReplayControlRequest effective = request != null
                ? request
                : new ReplayControlRequest(null, null, null, null, null, null);
        return replayService.controlReplay(matchId, effective);
    }

    @GetMapping("/matches/{matchId}/replay/status")
    @Operation(summary = "Get current replay progress and reconstructed score")
    public ReplayStatusResponse getReplayStatus(@PathVariable UUID matchId) {
        return replayService.getReplayStatus(matchId);
    }
}
