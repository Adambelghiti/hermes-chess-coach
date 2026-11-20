# Game-review API error contract

`POST /api/reviews/analyze` retains the existing successful response, including
`moveCount`, `positions`, `moves`, `statistics.white`, and `statistics.black`.
Errors handled by the review controller use `application/json` with exactly:

```json
{"status":400,"code":"INVALID_REQUEST","message":"Invalid review request"}
```

| HTTP | Code | Message | Conditions |
| --- | --- | --- | --- |
| 400 | `INVALID_REQUEST` | Invalid review request | Invalid JSON/types, missing/null/blank PGN, PGN over 10,000 characters, depth outside 8–16. |
| 400 | `INVALID_PGN` | PGN is malformed or contains illegal moves | PGN parsing/replay failure, malformed/unbalanced tags/comments/variations, invalid starting FEN, multiple games/trailing text, variation nesting over 32. |
| 503 | `ENGINE_UNAVAILABLE` | Chess engine is unavailable | Engine startup, I/O/protocol failures, or interrupted engine operation. |
| 504 | `ENGINE_TIMEOUT` | Chess engine operation timed out | The engine watchdog terminates an operation, including MultiPV analysis. |
| 500 | `INTERNAL_ERROR` | Unable to review game | Unexpected application failures, without classifying them as client errors. |

The response never copies exception text, causes, stack traces, engine paths,
or user-provided PGN. Error advice is scoped to the game-review controller;
other APIs retain their existing behavior. The existing controller's Java
validation exceptions remain unchanged.

`depth` remains optional/null (default 12); a supplied value must be a JSON
integer, not a float, boolean, object, or numeric string. `pgn` must be a JSON
string. Unknown-field handling is unchanged. PGNs may omit headers or the
result marker; missing result markers are normalized to `*` so chesslib does
not silently discard moves. Empty games remain valid. BOM, brace comments,
semicolon comments, and balanced variations are supported. Only one game is
accepted per request. PGN tags must be well-formed, one per line before moves.

The watchdog remains **15 seconds per engine operation**, not per game. It
kills the engine process and reports a typed timeout rather than detecting
timeouts by matching error-message text. Both evaluation and MultiPV use it.
Interrupted engine calls return 503 and restore the thread's interrupt flag.

## Verification and references

Run `./mvnw.cmd clean test` from `backend` on Windows. The HTTP integration
tests load the application and its real MVC configuration, exception advice,
PGN parser, review service and statistics service. Only engine/tactical
boundaries are mocked to inject deterministic failures. Process-level tests
exercise the real watchdog with a controlled hung process and malformed UCI
output; existing engine smoke tests still run when Stockfish is installed.

Implementation follows the pinned versions' official sources:

- [Spring Framework 7.0.10 controller-scoped REST advice](https://github.com/spring-projects/spring-framework/blob/v7.0.10/spring-web/src/main/java/org/springframework/web/bind/annotation/RestControllerAdvice.java).
- [Spring Boot 4.1.2 MockMvc integration configuration](https://github.com/spring-projects/spring-boot/blob/v4.1.2/module/spring-boot-webmvc-test/src/main/java/org/springframework/boot/webmvc/test/autoconfigure/AutoConfigureMockMvc.java).
- [Jackson 3.1.7 deserialization API](https://github.com/FasterXML/jackson-databind/blob/jackson-databind-3.1.7/src/main/java/tools/jackson/databind/ValueDeserializer.java).
- [chesslib 1.3.7 game loader](https://github.com/bhlangonijr/chesslib/blob/1.3.7/src/main/java/com/github/bhlangonijr/chesslib/pgn/GameLoader.java).

## Remaining production risks

The asynchronous API now provides bounded workers/queue, deadlines and engine
process limits; see [asynchronous game reviews](asynchronous-game-reviews.md).
The synchronous endpoint still has no whole-review deadline or job admission
limit. The points below describe the original synchronous deployment concerns;
engine operations now share the process permit cap described in that document.

- Reviews are synchronous and sequential. A long game can consume many
  15-second operations; there is no whole-review deadline, concurrency cap,
  queue, rate limiting or client-disconnect cancellation.
- The 10,000-character limit is checked after JSON decoding, not as a limit on
  raw HTTP bytes/unknown fields. Configure ingress request-size and read-time
  limits before exposing this endpoint publicly.
- No application authentication/authorization is configured; deployment
  controls must restrict access to this compute-intensive endpoint.
- Validation delegates chess legality/PGN semantics to chesslib, with a small
  structural guard rather than a full independent PGN validator. Further
  parser fuzzing and load testing are recommended.
- The contract covers errors resolved inside this MVC endpoint. Ingress,
  servlet-container, routing and content-negotiation errors are not covered
  by this controller-scoped advice. Add deployment-level error contracts and
  protected operational telemetry/correlation IDs as needed.
