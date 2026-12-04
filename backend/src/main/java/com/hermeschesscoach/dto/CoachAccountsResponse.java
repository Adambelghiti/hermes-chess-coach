package com.hermeschesscoach.dto;

import java.util.List;

public record CoachAccountsResponse(
        boolean configured,
        List<CoachAccountInfo> accounts,
        CoachRefreshStatus refresh
) {

    public CoachAccountsResponse {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
    }
}
