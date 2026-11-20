package com.hermeschesscoach.service;

import java.io.IOException;

public class EngineTimeoutException extends IOException {
    public EngineTimeoutException(Throwable cause) {
        super("Chess engine operation timed out", cause);
    }
}
