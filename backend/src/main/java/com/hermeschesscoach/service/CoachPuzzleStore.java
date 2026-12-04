package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachPuzzleProgress;
import com.hermeschesscoach.model.CoachPuzzleProgressFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persists spaced-repetition state for personal puzzles. Progress lives beside
 * the coach dataset so deleting the cache does not wipe training history.
 */
@Service
public class CoachPuzzleStore {

    private static final Logger LOG = LoggerFactory.getLogger(CoachPuzzleStore.class);
    private static final String FILE = "puzzles.json";

    private final Path dataDirectory;
    private final JsonMapper mapper;

    public CoachPuzzleStore(@Value("${coach.data-dir:data/coach}") String dataDirectory) {
        this.dataDirectory = Path.of(dataDirectory).toAbsolutePath().normalize();
        this.mapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .build();
    }

    public Map<String, CoachPuzzleProgress> load() {
        Path file = dataDirectory.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        try {
            CoachPuzzleProgressFile stored =
                    mapper.readValue(file, CoachPuzzleProgressFile.class);
            Map<String, CoachPuzzleProgress> byId = new LinkedHashMap<>();
            for (CoachPuzzleProgress progress : stored.puzzles()) {
                if (progress != null && progress.id() != null) {
                    byId.put(progress.id(), progress);
                }
            }
            return byId;
        } catch (JacksonException error) {
            // A corrupt training history must not break the puzzle tab.
            LOG.warn("Ignoring unreadable puzzle progress at {}", file);
            return Map.of();
        }
    }

    public synchronized void save(List<CoachPuzzleProgress> progress) {
        try {
            Files.createDirectories(dataDirectory);
            Path file = dataDirectory.resolve(FILE);
            Path temporary = dataDirectory.resolve(FILE + ".tmp");
            mapper.writeValue(temporary, new CoachPuzzleProgressFile(progress));
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Unable to persist puzzle progress", error);
        }
    }
}
