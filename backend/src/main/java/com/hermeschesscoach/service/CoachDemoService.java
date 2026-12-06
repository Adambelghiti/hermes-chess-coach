package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachAccountInfo;
import com.hermeschesscoach.dto.CoachAccountsResponse;
import com.hermeschesscoach.dto.CoachBrilliant;
import com.hermeschesscoach.dto.CoachCompareResponse;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachPuzzle;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.dto.CoachWorstGame;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Read-only public demo. When enabled, owner and opponent usernames are replaced
 * with stable aliases and every mutating endpoint is refused. The real data is
 * still served from the cached dataset, so a demo deployment never needs
 * credentials or outbound Chess.com access.
 */
@Service
public class CoachDemoService {

    private final boolean enabled;
    private final Map<String, String> aliases = new HashMap<>();

    public CoachDemoService(@Value("${coach.demo.enabled:false}") boolean enabled,
            CoachAccountService accounts) {
        this.enabled = enabled;
        if (accounts != null) {
            int index = 1;
            for (String account : accounts.accounts()) {
                aliases.put(account.toLowerCase(Locale.ROOT), "Player " + index++);
            }
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public void requireWritable(String action) {
        if (enabled) {
            throw new CoachDemoReadOnlyException(action);
        }
    }

    public String maskAccount(String username) {
        if (!enabled || username == null) {
            return username;
        }
        return aliases.getOrDefault(username.toLowerCase(Locale.ROOT), "Player");
    }

    public String maskOpponent(String username) {
        if (!enabled || username == null) {
            return username;
        }
        return "Opponent";
    }

    public CoachAccountsResponse accounts(CoachAccountsResponse source) {
        if (!enabled || source == null) {
            return source;
        }
        List<CoachAccountInfo> masked = source.accounts().stream()
                .map(info -> new CoachAccountInfo(
                        maskAccount(info.username()), info.games(), info.flaggedMoves()))
                .toList();
        return new CoachAccountsResponse(source.configured(), masked, refresh(source.refresh()));
    }

    /** Refresh snapshots carry the configured account list; mask it as well. */
    public CoachRefreshStatus refresh(CoachRefreshStatus source) {
        if (!enabled || source == null) {
            return source;
        }
        return new CoachRefreshStatus(
                source.state(), source.completed(), source.total(), source.message(),
                source.startedAt(), source.finishedAt(),
                source.accounts().stream().map(this::maskAccount).toList());
    }

    public CoachInsightsResponse insights(CoachInsightsResponse source) {
        if (!enabled || source == null) {
            return source;
        }
        return new CoachInsightsResponse(
                source.accounts().stream().map(this::maskAccount).toList(),
                source.generatedAt(), source.date(), source.games(), source.flaggedMoves(),
                source.minRating(), source.maxRating(), daily(source.daily()),
                source.radar(), source.openings(), source.moveNumbers(), source.phases(),
                source.pieces(), source.squares(), source.patterns(), source.trend(),
                source.baselineRadar(), source.trendDays(), source.repertoire(),
                source.sessions());
    }

    public List<CoachBrilliant> brilliants(List<CoachBrilliant> source) {
        if (!enabled || source == null) {
            return source;
        }
        return source.stream().map(item -> new CoachBrilliant(
                null, maskAccount(item.account()), item.color(),
                maskOpponent(item.opponent()), item.opponentRating(), item.result(),
                item.playedAt(), item.timeClass(), item.moveNumber(), item.ply(), item.san(),
                item.uci(), item.beforeFen(), item.afterFen(), item.bestMove(),
                item.centipawns(), item.mateIn(), item.sacrificeValue(), item.reason()))
                .toList();
    }

    public CoachPuzzlesResponse puzzles(CoachPuzzlesResponse source) {
        if (!enabled || source == null) {
            return source;
        }
        return new CoachPuzzlesResponse(
                source.puzzles().stream().map(this::puzzle).toList(),
                source.due(), source.total());
    }

    public CoachPuzzleAttemptResponse attempt(CoachPuzzleAttemptResponse source) {
        if (!enabled || source == null) {
            return source;
        }
        return new CoachPuzzleAttemptResponse(
                source.id(), source.correct(), source.playedUci(), source.bestMove(),
                source.line(), source.lineSan(), source.centipawns(), source.mateIn(),
                source.message(), puzzle(source.puzzle()));
    }

    public CoachCompareResponse compare(CoachCompareResponse source) {
        if (!enabled || source == null) {
            return source;
        }
        return new CoachCompareResponse(source.from(), source.to(),
                insights(source.fromInsights()), insights(source.toInsights()));
    }

    private CoachDailySummary daily(CoachDailySummary daily) {
        if (daily == null || daily.worstGame() == null) {
            return daily;
        }
        CoachWorstGame worst = daily.worstGame();
        CoachWorstGame masked = new CoachWorstGame(
                null, maskAccount(worst.account()), worst.color(),
                maskOpponent(worst.opponent()), worst.opponentRating(), worst.result(),
                worst.playedAt(), worst.moveCount(), worst.blunders(),
                worst.averageCentipawnLoss());
        return new CoachDailySummary(daily.date(), daily.games(), daily.mistakes(),
                daily.blunders(), daily.brilliantMoves(), daily.averageCentipawnLoss(), masked);
    }

    private CoachPuzzle puzzle(CoachPuzzle puzzle) {
        if (puzzle == null) {
            return null;
        }
        return new CoachPuzzle(
                puzzle.id(), null, maskAccount(puzzle.account()), puzzle.color(),
                maskOpponent(puzzle.opponent()), puzzle.opponentRating(), puzzle.playedAt(),
                puzzle.moveNumber(), puzzle.ply(), puzzle.fen(), puzzle.playedSan(),
                puzzle.playedUci(), puzzle.classification(), puzzle.centipawnLoss(),
                puzzle.phase(), puzzle.patterns(), puzzle.dueDate(), puzzle.attempts(),
                puzzle.successes(), puzzle.intervalDays(), puzzle.due());
    }
}
