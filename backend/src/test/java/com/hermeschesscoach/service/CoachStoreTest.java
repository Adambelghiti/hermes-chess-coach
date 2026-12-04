package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachGameRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachStoreTest {

    @TempDir
    Path directory;

    @Test
    void shouldReturnAnEmptyDatasetBeforeTheFirstSave() {
        CoachStore store = new CoachStore(directory.resolve("nested").toString());

        assertEquals(CoachDataset.empty(), store.load());
    }

    @Test
    void shouldRoundTripTheDatasetAndOverwritePreviousData() {
        CoachStore store = new CoachStore(directory.toString());
        CoachGameRecord game = new CoachGameRecord(
                "https://chess.com/game/1", "alice", "WHITE", 1500, "bob", "WIN",
                "2026-01-01", "C20", "King's Pawn Game", 20, List.of());

        store.save(new CoachDataset("2026-01-01T00:00:00Z", List.of(game)));

        CoachDataset loaded = store.load();
        assertEquals("2026-01-01T00:00:00Z", loaded.generatedAt());
        assertEquals(1, loaded.games().size());
        assertEquals("https://chess.com/game/1", loaded.games().getFirst().url());

        store.save(CoachDataset.empty());
        assertTrue(store.load().games().isEmpty());
    }

    @Test
    void shouldCreateTheDataDirectoryOnSave() {
        Path nested = directory.resolve("deep/nested");
        new CoachStore(nested.toString()).save(CoachDataset.empty());

        assertTrue(Files.isDirectory(nested));
    }
}
