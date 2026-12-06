package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachDataset;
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
 * Small JSON persistence for the coach dataset. Keeps the project database-free
 * while surviving restarts. Writes go through a temporary file so a crash never
 * leaves a half-written dataset behind.
 *
 * <p>Datasets are scoped per owner: each authenticated caller gets its own
 * {@code <owner>/dataset.json}. Data written before ownership lived at the data
 * directory root; a new owner reads that legacy file once and then saves its own
 * copy, so an upgrade never loses the existing analysis.</p>
 */
@Service
public class CoachStore {

    private static final Logger LOG = LoggerFactory.getLogger(CoachStore.class);
    private static final String FILE = "dataset.json";

    private final Path dataDirectory;
    private final JsonMapper mapper;

    public CoachStore(@Value("${coach.data-dir:data/coach}") String dataDirectory) {
        this.dataDirectory = Path.of(dataDirectory).toAbsolutePath().normalize();
        this.mapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .build();
    }

    public CoachDataset load() {
        return load(CoachOwner.DEFAULT);
    }

    public CoachDataset load(String owner) {
        String normalized = CoachOwner.normalize(owner);
        Path file = file(normalized);
        if (!Files.isRegularFile(file) && !CoachOwner.DEFAULT.equals(normalized)) {
            // One-time read of the pre-ownership dataset.
            file = dataDirectory.resolve(FILE);
        }
        if (!Files.isRegularFile(file)) {
            return CoachDataset.empty();
        }
        try {
            return mapper.readValue(file, CoachDataset.class);
        } catch (JacksonException error) {
            // A corrupt cache must not take the whole coach feature down; the
            // next refresh rebuilds it from Chess.com.
            LOG.warn("Ignoring unreadable coach dataset at {}", file);
            return CoachDataset.empty();
        }
    }

    public synchronized void save(CoachDataset dataset) {
        save(CoachOwner.DEFAULT, dataset);
    }

    public synchronized void save(String owner, CoachDataset dataset) {
        String normalized = CoachOwner.normalize(owner);
        try {
            Path directory = directory(normalized);
            Files.createDirectories(directory);
            Path file = directory.resolve(FILE);
            Path temporary = directory.resolve(FILE + ".tmp");
            mapper.writeValue(temporary, dataset);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Unable to persist the coach dataset", error);
        }
    }

    private Path directory(String owner) {
        return CoachOwner.DEFAULT.equals(owner) ? dataDirectory : dataDirectory.resolve(owner);
    }

    private Path file(String owner) {
        return directory(owner).resolve(FILE);
    }
}
