package com.hermeschesscoach.dto;

import java.util.List;

/** State of the background account-import/analysis job. */
public record CoachRefreshStatus(
        String state,
        int completed,
        int total,
        String message,
        String startedAt,
        String finishedAt,
        List<String> accounts
) {

    public CoachRefreshStatus {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
    }

    public static CoachRefreshStatus idle(List<String> accounts) {
        return new CoachRefreshStatus("IDLE", 0, 0, null, null, null, accounts);
    }
}
