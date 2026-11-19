package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.MaterialEvaluationResponse;
import org.springframework.stereotype.Service;

@Service
public class MaterialEvaluationService {

    public int getPieceValue(char piece) {

        // Return the conventional material value.
        return switch (Character.toLowerCase(piece)) {
            case 'p' -> 100;
            case 'n', 'b' -> 300;
            case 'r' -> 500;
            case 'q' -> 900;
            default -> 0;
        };
    }

    public MaterialEvaluationResponse evaluateMaterial(
            String fen) {

        if (fen == null || fen.isBlank()) {
            throw new IllegalArgumentException("Invalid FEN");
        }

        // Extract the board placement.
        String placement = fen.split("\\s+")[0];

        int whiteMaterial = 0;
        int blackMaterial = 0;

        for (char piece : placement.toCharArray()) {

            int value = getPieceValue(piece);

            // Add the piece value to the correct side.
            if (Character.isUpperCase(piece)) {
                whiteMaterial += value;
            } else if (Character.isLowerCase(piece)) {
                blackMaterial += value;
            }
        }

        // Calculate the material balance.
        int balance = whiteMaterial - blackMaterial;

        return new MaterialEvaluationResponse(
                whiteMaterial,
                blackMaterial,
        balance
        );
    }
    public int calculateMaterialLoss(
            String beforeFen,
            String afterFen,
            String color) {

        MaterialEvaluationResponse before =
                evaluateMaterial(beforeFen);

        MaterialEvaluationResponse after =
                evaluateMaterial(afterFen);

        // Calculate the material lost by the selected player.
        return switch (color) {

            case "WHITE" ->
                before.whiteMaterial() - after.whiteMaterial();

            case "BLACK" ->
                before.blackMaterial() - after.blackMaterial();

            default -> throw new IllegalArgumentException(
                    "Invalid player color"
            );
        };
    }
}