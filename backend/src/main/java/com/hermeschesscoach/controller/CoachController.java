package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachStatusResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/coach")
public class CoachController {

    private final boolean engineConfigured;

    public CoachController(@Value("${stockfish.path:}") String stockfishPath) {
        this.engineConfigured = isEngineConfigured(stockfishPath);
    }

    @GetMapping("/status")
    public CoachStatusResponse getStatus() {
        // Static configuration hint only; real availability is /actuator/health/readiness.
        return new CoachStatusResponse(
                "Hermes Chess Coach",
                "READY",
                engineConfigured ? "CONFIGURED" : "NOT_CONFIGURED",
                "0.1.0"
        );
    }

    /**
     * True only when the configured engine can actually be resolved: an absolute
     * or relative path that exists, or a bare command name found on PATH.
     * A non-blank property alone is not enough, or a missing binary would be
     * reported as configured while every review fails with ENGINE_UNAVAILABLE.
     */
    static boolean isEngineConfigured(String stockfishPath) {
        if (stockfishPath == null || stockfishPath.isBlank()) return false;

        Path candidate;
        try {
            candidate = Path.of(stockfishPath.trim());
        } catch (InvalidPathException invalid) {
            return false;
        }

        if (candidate.isAbsolute() || stockfishPath.contains("/") || stockfishPath.contains("\\")) {
            return Files.isRegularFile(candidate);
        }
        return onPath(candidate.toString());
    }

    private static boolean onPath(String executable) {
        String path = System.getenv("PATH");
        if (path == null || path.isBlank()) return false;

        List<String> names = executableNames(executable);
        for (String directory : path.split(File.pathSeparator)) {
            if (directory.isBlank()) continue;
            for (String name : names) {
                try {
                    if (Files.isRegularFile(Path.of(directory, name))) return true;
                } catch (InvalidPathException ignored) {
                    // Malformed PATH entry; keep looking.
                }
            }
        }
        return false;
    }

    private static List<String> executableNames(String executable) {
        String lower = executable.toLowerCase(Locale.ROOT);
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                || lower.endsWith(".exe") || lower.endsWith(".cmd") || lower.endsWith(".bat")) {
            return List.of(executable);
        }
        return List.of(executable, executable + ".exe", executable + ".cmd", executable + ".bat");
    }
}
