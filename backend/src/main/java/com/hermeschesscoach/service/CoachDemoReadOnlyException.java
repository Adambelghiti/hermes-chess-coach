package com.hermeschesscoach.service;

/** Raised when a read-only demo deployment is asked to mutate state. */
public class CoachDemoReadOnlyException extends RuntimeException {

    public CoachDemoReadOnlyException(String action) {
        super(action + " is disabled in the read-only demo");
    }
}
