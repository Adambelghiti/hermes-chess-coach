package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachTrainingFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachTrainingStoreTest {

    @TempDir
    Path directory;

    @Test
    void returnsAnEmptyHistoryBeforeTheFirstSave() {
        CoachTrainingStore store = new CoachTrainingStore(directory.resolve("nested").toString());

        assertEquals(CoachTrainingFile.empty(), store.load());
    }

    @Test
    void roundTripsDrillCompletions() {
        CoachTrainingStore store = new CoachTrainingStore(directory.toString());
        CoachTrainingFile history = new CoachTrainingFile(Map.of(
                "TACTICS", List.of("2026-01-01", "2026-01-02"),
                "GENERIC_1", List.of("2026-01-02")));

        store.save(history);

        assertTrue(java.nio.file.Files.isRegularFile(directory.resolve("training.json")));
        assertEquals(history, store.load());
    }

    @Test
    void ignoresACorruptHistoryFile() throws Exception {
        java.nio.file.Files.writeString(directory.resolve("training.json"), "{not json");
        CoachTrainingStore store = new CoachTrainingStore(directory.toString());

        assertEquals(CoachTrainingFile.empty(), store.load());
    }

    @Test
    void isolatesHistoryByOwner() {
        CoachTrainingStore store = new CoachTrainingStore(directory.toString());
        CoachTrainingFile alice = new CoachTrainingFile(Map.of("TACTICS", List.of("2026-01-01")));
        CoachTrainingFile bob = new CoachTrainingFile(Map.of("OPENING", List.of("2026-01-02")));

        store.save("alice", alice);
        store.save("bob", bob);

        assertEquals(alice, store.load("alice"));
        assertEquals(bob, store.load("bob"));
    }
}
