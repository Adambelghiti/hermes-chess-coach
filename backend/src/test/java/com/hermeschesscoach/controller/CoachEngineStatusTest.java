package com.hermeschesscoach.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachEngineStatusTest {

    @Test
    void reportsConfiguredOnlyWhenTheBinaryCanBeResolved(@TempDir Path directory) throws Exception {
        Path engine = Files.createFile(directory.resolve("stockfish.exe"));

        assertTrue(CoachController.isEngineConfigured(engine.toString()));
        assertFalse(CoachController.isEngineConfigured("definitely-not-installed-engine-xyz"));
        assertFalse(CoachController.isEngineConfigured(directory.resolve("missing.exe").toString()));
        assertFalse(CoachController.isEngineConfigured(""));
        assertFalse(CoachController.isEngineConfigured("   "));
        assertFalse(CoachController.isEngineConfigured(null));
    }
}
