package com.hermeschesscoach.service;

public class InvalidPgnException extends RuntimeException {
    public InvalidPgnException(Throwable cause) {
        super("Invalid PGN", cause);
    }
}
