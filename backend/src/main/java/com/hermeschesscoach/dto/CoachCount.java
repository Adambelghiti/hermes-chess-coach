package com.hermeschesscoach.dto;

/** Generic label/count pair used by the coach insight buckets. */
public record CoachCount(String key, String label, int count) {}
