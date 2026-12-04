package com.hermeschesscoach.dto;

/** Request body for one puzzle attempt; only a UCI move is accepted. */
public record PuzzleAttemptRequest(String uci) {}
