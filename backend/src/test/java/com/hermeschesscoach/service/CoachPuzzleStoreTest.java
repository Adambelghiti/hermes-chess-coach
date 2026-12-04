package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachPuzzleProgress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachPuzzleStoreTest {

    @TempDir
    Path directory;

    @Test
    void shouldReturnNoProgressBeforeTheFirstSave() {
        assertTrue(new CoachPuzzleStore(directory.resolve("puzzles").toString()).load().isEmpty());
    }

    @Test
    void shouldRoundTripProgressByPuzzleId() {
        CoachPuzzleStore store = new CoachPuzzleStore(directory.toString());
        CoachPuzzleProgress progress = new CoachPuzzleProgress(
                "puzzle-1", 3, 2, 1, 3, "2026-01-05", "2026-01-02T12:00:00Z");

        store.save(List.of(progress));

        Map<String, CoachPuzzleProgress> loaded = store.load();
        assertEquals(1, loaded.size());
        assertEquals(3, loaded.get("puzzle-1").attempts());
        assertEquals("2026-01-05", loaded.get("puzzle-1").dueDate());
    }
}
