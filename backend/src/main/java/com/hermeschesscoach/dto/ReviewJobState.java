package com.hermeschesscoach.dto;

public enum ReviewJobState {
    QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED, TIMED_OUT;

    public boolean terminal() {
        return this != QUEUED && this != RUNNING;
    }
}
