package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.model.CoachDataset;

import java.time.LocalDate;

/** Published after a refresh has persisted its dataset. */
public record CoachRefreshCompletedEvent(
        CoachRefreshStatus status,
        CoachDataset dataset,
        LocalDate date
) {}
