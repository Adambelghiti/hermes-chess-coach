package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachTrainingFile;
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

/**
 * Persists drill completions beside the coach dataset. Keeping them in a
 * separate file means clearing the analysis cache never erases training history.
 * History is scoped per owner so one caller's streak never leaks into another's.
 */
@Service
public class CoachTrainingStore {

    private static final Logger LOG = LoggerFactory.getLogger(CoachTrainingStore.class);
    private static final String FILE = "training.json";

    private final Path dataDirectory;
    private final JsonMapper mapper;

    public CoachTrainingStore(@Value("${coach.data-dir:data/coach}") String dataDirectory) {
        this.dataDirectory = Path.of(dataDirectory).toAbsolutePath().normalize();
        this.mapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .build();
    }

    public CoachTrainingFile load() {
        return load(CoachOwner.DEFAULT);
    }

    public CoachTrainingFile load(String owner) {
        String normalized = CoachOwner.normalize(owner);
        Path file = file(normalized);
        if (!Files.isRegularFile(file) && !CoachOwner.DEFAULT.equals(normalized)) {
            // One-time read of pre-ownership training history.
            file = dataDirectory.resolve(FILE);
        }
        if (!Files.isRegularFile(file)) {
            return CoachTrainingFile.empty();
        }
        try {
            CoachTrainingFile stored = mapper.readValue(file, CoachTrainingFile.class);
            return stored == null ? CoachTrainingFile.empty() : stored;
        } catch (JacksonException error) {
            // A corrupt training history must not break the coach page.
            LOG.warn("Ignoring unreadable training history at {}", file);
            return CoachTrainingFile.empty();
        }
    }

    public synchronized void save(CoachTrainingFile history) {
        save(CoachOwner.DEFAULT, history);
    }

    public synchronized void save(String owner, CoachTrainingFile history) {
        String normalized = CoachOwner.normalize(owner);
        try {
            Path directory = directory(normalized);
            Files.createDirectories(directory);
            Path file = directory.resolve(FILE);
            Path temporary = directory.resolve(FILE + ".tmp");
            mapper.writeValue(temporary, history == null ? CoachTrainingFile.empty() : history);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Unable to persist training history", error);
        }
    }

    private Path directory(String owner) {
        return CoachOwner.DEFAULT.equals(owner) ? dataDirectory : dataDirectory.resolve(owner);
    }

    private Path file(String owner) {
        return directory(owner).resolve(FILE);
    }
}
