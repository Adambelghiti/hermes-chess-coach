package com.hermeschesscoach.service;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parses a calibration manifest without touching the filesystem.
 *
 * <p>Two shapes are supported:</p>
 * <ul>
 *   <li>Legacy: {@code file,ply,label} with no header row.</li>
 *   <li>Named: a header row containing at least {@code file}, {@code ply} and
 *       {@code label}, plus optional {@code case_id}, {@code rating},
 *       {@code engine}, {@code time_class} and {@code note}.</li>
 * </ul>
 *
 * <p>Blank lines and lines starting with {@code #} are ignored. Quoted fields
 * may contain commas and doubled quotes.</p>
 */
final class CalibrationManifest {

    private static final Set<String> KNOWN_COLUMNS = Set.of(
            "case_id", "file", "ply", "label", "rating", "engine", "time_class", "note");

    private static final Set<String> REQUIRED_COLUMNS = Set.of(
            "file", "ply", "label");

    private CalibrationManifest() {
    }

    static List<CalibrationCase> parse(List<String> lines) {
        List<List<String>> rows = new ArrayList<>();

        for (String line : lines) {
            if (line == null || line.isBlank() || line.trim().startsWith("#")) {
                continue;
            }
            rows.add(parseRow(line));
        }

        if (rows.isEmpty()) {
            return List.of();
        }

        List<CalibrationCase> cases = looksLikeHeader(rows.getFirst())
                ? parseWithHeader(rows)
                : parseLegacy(rows);

        rejectDuplicateIds(cases);
        return cases;
    }

    private static boolean looksLikeHeader(List<String> row) {
        long known = row.stream()
                .map(CalibrationManifest::normalizeColumn)
                .filter(KNOWN_COLUMNS::contains)
                .count();
        return known >= 2;
    }

    private static List<CalibrationCase> parseWithHeader(List<List<String>> rows) {
        List<String> header = rows.getFirst().stream()
                .map(CalibrationManifest::normalizeColumn)
                .toList();

        for (String column : header) {
            if (!KNOWN_COLUMNS.contains(column)) {
                throw new IllegalArgumentException(
                        "Unknown calibration column: " + column);
            }
        }

        for (String required : REQUIRED_COLUMNS) {
            if (!header.contains(required)) {
                throw new IllegalArgumentException(
                        "Missing required calibration column: " + required);
            }
        }

        if (header.size() != new LinkedHashSet<>(header).size()) {
            throw new IllegalArgumentException(
                    "Duplicate calibration column in header: " + header);
        }

        List<CalibrationCase> cases = new ArrayList<>();

        for (List<String> row : rows.subList(1, rows.size())) {
            if (row.size() != header.size()) {
                throw new IllegalArgumentException(
                        "Calibration row has " + row.size()
                                + " columns but the header has " + header.size()
                                + ": " + row);
            }
            cases.add(toCase(header, row));
        }

        return cases;
    }

    private static List<CalibrationCase> parseLegacy(List<List<String>> rows) {
        List<CalibrationCase> cases = new ArrayList<>();

        for (List<String> row : rows) {
            if (row.size() != 3) {
                throw new IllegalArgumentException(
                        "Invalid legacy calibration row (expected file,ply,label): " + row);
            }
            cases.add(toCase(
                    List.of("file", "ply", "label"),
                    row));
        }

        return cases;
    }

    private static CalibrationCase toCase(List<String> header, List<String> row) {
        String fileName = required(header, row, "file");
        validateFileName(fileName);

        int ply = positiveInt(required(header, row, "ply"), "ply");
        boolean expectedBrilliant = parseLabel(required(header, row, "label"));

        String suppliedId = optional(header, row, "case_id");
        String caseId = suppliedId == null ? fileName + ":" + ply : suppliedId;

        Integer rating = optionalRating(optional(header, row, "rating"));

        return new CalibrationCase(
                caseId,
                fileName,
                ply,
                expectedBrilliant,
                rating,
                optional(header, row, "engine"),
                optional(header, row, "time_class"),
                optional(header, row, "note"));
    }

    private static String required(List<String> header, List<String> row, String column) {
        String value = optional(header, row, column);
        if (value == null) {
            throw new IllegalArgumentException(
                    "Missing required value for calibration column: " + column);
        }
        return value;
    }

    private static String optional(List<String> header, List<String> row, String column) {
        int index = header.indexOf(column);
        if (index < 0 || index >= row.size()) {
            return null;
        }
        String value = row.get(index).trim();
        return value.isEmpty() ? null : value;
    }

    private static boolean parseLabel(String value) {
        return switch (value.toUpperCase(Locale.ROOT)) {
            case "BRILLIANT" -> true;
            case "NOT_BRILLIANT" -> false;
            default -> throw new IllegalArgumentException(
                    "Invalid calibration label (expected BRILLIANT or NOT_BRILLIANT): " + value);
        };
    }

    private static int positiveInt(String value, String column) {
        final int parsed;
        try {
            parsed = Integer.parseInt(value.trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(
                    "Invalid integer for calibration column " + column + ": " + value, error);
        }
        if (parsed <= 0) {
            throw new IllegalArgumentException(
                    "Calibration column " + column + " must be positive: " + value);
        }
        return parsed;
    }

    private static Integer optionalRating(String value) {
        if (value == null) {
            return null;
        }
        int rating = positiveInt(value, "rating");
        if (rating < 100 || rating > 3500) {
            throw new IllegalArgumentException(
                    "Calibration rating must be between 100 and 3500: " + value);
        }
        return rating;
    }

    private static void validateFileName(String fileName) {
        final Path path;
        try {
            path = Path.of(fileName);
        } catch (InvalidPathException error) {
            throw new IllegalArgumentException(
                    "Invalid calibration file path: " + fileName, error);
        }

        if (path.isAbsolute()) {
            throw new IllegalArgumentException(
                    "Calibration file path must be relative: " + fileName);
        }

        for (Path part : path) {
            if ("..".equals(part.toString())) {
                throw new IllegalArgumentException(
                        "Calibration file path must stay inside the manifest directory: " + fileName);
            }
        }
    }

    private static void rejectDuplicateIds(List<CalibrationCase> cases) {
        Set<String> seen = new LinkedHashSet<>();
        for (CalibrationCase calibrationCase : cases) {
            if (!seen.add(calibrationCase.caseId())) {
                throw new IllegalArgumentException(
                        "Duplicate calibration case_id: " + calibrationCase.caseId());
            }
        }
    }

    private static String normalizeColumn(String value) {
        return value.trim()
                .toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
    }

    private static List<String> parseRow(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;

        for (int index = 0; index < line.length(); index++) {
            char character = line.charAt(index);

            if (quoted) {
                if (character == '"') {
                    if (index + 1 < line.length() && line.charAt(index + 1) == '"') {
                        current.append('"');
                        index++;
                    } else {
                        quoted = false;
                    }
                } else {
                    current.append(character);
                }
                continue;
            }

            if (character == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else if (character == '"') {
                if (!current.toString().isBlank()) {
                    throw new IllegalArgumentException(
                            "Unexpected quote in calibration row: " + line);
                }
                current.setLength(0);
                quoted = true;
            } else {
                current.append(character);
            }
        }

        if (quoted) {
            throw new IllegalArgumentException(
                    "Unterminated quote in calibration row: " + line);
        }

        fields.add(current.toString());
        return fields;
    }
}
