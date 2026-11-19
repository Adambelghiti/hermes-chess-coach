package com.hermeschesscoach.dto;

public record MaterialEvaluationResponse(
        int whiteMaterial,
        int blackMaterial,
        int balance
) {}