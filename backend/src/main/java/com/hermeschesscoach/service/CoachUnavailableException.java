package com.hermeschesscoach.service;

/** Raised when Stockfish cannot answer a coach request. */
public class CoachUnavailableException extends RuntimeException {

    public CoachUnavailableException(String message) {
        super(message);
    }
}
