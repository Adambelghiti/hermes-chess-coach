package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CalibrationManifestTest {

    @Test
    void parsesLegacyThreeColumnManifest() {
        var cases = CalibrationManifest.parse(List.of(
                "# supplied labels",
                "",
                "game01.pgn,25,BRILLIANT",
                "game03.pgn,15,NOT_BRILLIANT"
        ));

        assertEquals(2, cases.size());

        CalibrationCase first = cases.getFirst();
        assertEquals("game01.pgn:25", first.caseId());
        assertEquals("game01.pgn", first.fileName());
        assertEquals(25, first.ply());
        assertTrue(first.expectedBrilliant());
        assertNull(first.rating());
        assertNull(first.engine());
        assertNull(first.timeClass());
        assertNull(first.note());

        assertFalse(cases.getLast().expectedBrilliant());
    }

    @Test
    void parsesNamedColumnsAndOptionalMetadata() {
        var cases = CalibrationManifest.parse(List.of(
                "case_id,file,ply,label,rating,engine,time_class,note",
                "g1,game01.pgn,25,BRILLIANT,1721,Torch Human / Standard,rapid,first look",
                "g2,game02.pgn,42,NOT_BRILLIANT,,Stockfish 16.1 NNUE,blitz,"
        ));

        assertEquals(2, cases.size());

        CalibrationCase first = cases.getFirst();
        assertEquals("g1", first.caseId());
        assertEquals(1721, first.rating());
        assertEquals("Torch Human / Standard", first.engine());
        assertEquals("rapid", first.timeClass());
        assertEquals("first look", first.note());

        CalibrationCase second = cases.getLast();
        assertNull(second.rating());
        assertEquals("Stockfish 16.1 NNUE", second.engine());
        assertEquals("g2", second.caseId());
        assertNull(second.note());
    }

    @Test
    void acceptsQuotedCommasAndEscapedQuotes() {
        var cases = CalibrationManifest.parse(List.of(
                "case_id,file,ply,label,note",
                "g1,game01.pgn,25,BRILLIANT,\"reviewed, manually\"",
                "g2,game02.pgn,42,NOT_BRILLIANT,\"said \"\"wow\"\", then left\""
        ));

        assertEquals("reviewed, manually", cases.getFirst().note());
        assertEquals("said \"wow\", then left", cases.getLast().note());
    }

    @Test
    void headerNamesAreCaseInsensitive() {
        var cases = CalibrationManifest.parse(List.of(
                "CASE_ID,File,Ply,Label",
                "g1,game01.pgn,25,BRILLIANT"
        ));

        assertEquals("g1", cases.getFirst().caseId());
        assertTrue(cases.getFirst().expectedBrilliant());
    }

    @Test
    void rejectsUnknownColumnsInsteadOfSilentlyIgnoringThem() {
        var error = assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label,tempo",
                        "game.pgn,25,BRILLIANT,fast"
                )));

        assertTrue(error.getMessage().contains("tempo"), error.getMessage());
    }

    @Test
    void rejectsMissingRequiredColumns() {
        var error = assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply",
                        "game.pgn,25"
                )));

        assertTrue(error.getMessage().contains("label"), error.getMessage());
    }

    @Test
    void rejectsDuplicateCaseIds() {
        var error = assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "case_id,file,ply,label",
                        "same,game01.pgn,25,BRILLIANT",
                        "same,game02.pgn,42,NOT_BRILLIANT"
                )));

        assertTrue(error.getMessage().contains("same"), error.getMessage());
    }

    @Test
    void rejectsPathsThatEscapeTheManifestDirectory() {
        assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label",
                        "../secret.pgn,25,BRILLIANT"
                )));

        String absolute = Path.of("secret.pgn").toAbsolutePath().toString();
        assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label",
                        absolute + ",25,BRILLIANT"
                )));
    }

    @Test
    void rejectsInvalidLabelsPlyAndRating() {
        assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label",
                        "game.pgn,25,MAYBE"
                )));

        assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label",
                        "game.pgn,0,BRILLIANT"
                )));

        assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label,rating",
                        "game.pgn,25,BRILLIANT,5000"
                )));
    }

    @Test
    void rejectsUnterminatedQuotes() {
        assertThrows(IllegalArgumentException.class, () ->
                CalibrationManifest.parse(List.of(
                        "file,ply,label,note",
                        "game.pgn,25,BRILLIANT,\"never closed"
                )));
    }
}
