package com.hermeschesscoach.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The two Chess.com accounts the coach is allowed to analyse. They are
 * configured with {@code COACH_ACCOUNTS=name1,name2}; nothing is accepted from
 * the browser, so the coach can never be pointed at somebody else's history.
 */
@Service
public class CoachAccountService {

    private static final int MAX_ACCOUNTS = 2;
    private static final String USERNAME = "[A-Za-z0-9_-]{1,25}";

    private final List<String> accounts;

    public CoachAccountService(@Value("${coach.accounts:}") String configured) {
        this.accounts = parse(configured);
    }

    public List<String> accounts() {
        return accounts;
    }

    public boolean configured() {
        return !accounts.isEmpty();
    }

    private static List<String> parse(String configured) {
        if (configured == null || configured.isBlank()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : configured.split(",", -1)) {
            String username = raw.trim().toLowerCase(Locale.ROOT);
            if (username.isEmpty() || !username.matches(USERNAME)) {
                throw new IllegalArgumentException("COACH_ACCOUNTS contains an invalid Chess.com username");
            }
            unique.add(username);
        }
        if (unique.size() > MAX_ACCOUNTS) {
            throw new IllegalArgumentException("COACH_ACCOUNTS accepts at most two accounts");
        }
        return List.copyOf(new ArrayList<>(unique));
    }
}
