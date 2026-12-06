package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ChessArchivesResponse;
import com.hermeschesscoach.dto.ChessMonthlyGamesResponse;
import com.hermeschesscoach.dto.ChessPlayerResponse;
import com.hermeschesscoach.operations.CoachMetrics;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.client.RestClientException;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import java.io.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class ChessComService {

    private final RestClient restClient;
    private final Semaphore requests;
    private final CoachMetrics metrics;
    private final int maxRetries;
    private final long retryDelayMillis;

    public ChessComService(RestClient.Builder builder) {
        this(builder, 4 * 1024 * 1024, 4, CoachMetrics.noop(), 2, 250);
    }

    @Autowired
    public ChessComService(RestClient.Builder builder,
            @Value("${chesscom.max-response-bytes:4194304}") int maxBytes,
            @Value("${chesscom.max-concurrent:4}") int maxConcurrent,
            CoachMetrics metrics,
            @Value("${chesscom.max-retries:2}") int maxRetries,
            @Value("${chesscom.retry-delay-millis:250}") long retryDelayMillis) {
        if (maxBytes < 1024 || maxBytes > 16 * 1024 * 1024 || maxConcurrent < 1 || maxConcurrent > 16)
            throw new IllegalArgumentException("Invalid upstream resource limits");
        if (maxRetries < 0 || maxRetries > 5)
            throw new IllegalArgumentException("Chess.com retries must be 0–5");
        if (retryDelayMillis < 0 || retryDelayMillis > 5000)
            throw new IllegalArgumentException("Chess.com retry delay must be 0–5000 ms");
        this.metrics = metrics == null ? CoachMetrics.noop() : metrics;
        this.maxRetries = maxRetries;
        this.retryDelayMillis = retryDelayMillis;
        requests = new Semaphore(maxConcurrent);
        this.restClient = builder
                .baseUrl("https://api.chess.com/pub")
                .defaultHeader("User-Agent", "HermesChessCoach/0.1")
                .requestInterceptor((request, body, execution) -> {
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                    ClientHttpResponse response = execution.execute(request, body);
                    try {
                        if (response.getStatusCode().is3xxRedirection())
                            throw new IOException("Upstream redirect rejected");
                        if (response.getHeaders().getContentLength() > maxBytes)
                            throw new ResponseLimitExceededException();
                        InputStream limited = new FilterInputStream(response.getBody()) {
                            int remaining = maxBytes;
                            private void count(int size) throws IOException {
                                if (size > 0) remaining -= size;
                                if (remaining < 0 || System.nanoTime() - deadline >= 0) throw new ResponseLimitExceededException();
                            }
                            @Override public int read() throws IOException { count(0); int value = in.read(); count(value < 0 ? 0 : 1); return value; }
                            @Override public int read(byte[] b, int off, int len) throws IOException {
                                count(0); int size = in.read(b, off, Math.min(len, remaining + 1)); count(size); return size;
                            }
                        };
                        return new ClientHttpResponse() {
                            @Override public HttpStatusCode getStatusCode() throws IOException { return response.getStatusCode(); }
                            @Override public String getStatusText() throws IOException { return response.getStatusText(); }
                            @Override public HttpHeaders getHeaders() { return response.getHeaders(); }
                            @Override public InputStream getBody() { return limited; }
                            @Override public void close() { response.close(); }
                        };
                    } catch (IOException error) { response.close(); throw error; }
                })
                .build();
    }

    public ChessPlayerResponse getPlayer(String username){
        return get("/player/{username}", ChessPlayerResponse.class, normalizeUsername(username));
    }

    public ChessArchivesResponse getArchives(String username){
        return get("/player/{username}/games/archives", ChessArchivesResponse.class, normalizeUsername(username));
    }

    public ChessMonthlyGamesResponse getMonthlyGames(String username, int year, int month){
        String normalized = normalizeUsername(username);
        if (year < 2000 || year > 2100 || month < 1 || month > 12)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid archive date");
        return get("/player/{username}/games/{year}/{month}", ChessMonthlyGamesResponse.class,
                normalized, year, String.format(java.util.Locale.ROOT, "%02d", month));
    }

    private String normalizeUsername(String username) {
        if (username == null || !username.matches("[A-Za-z0-9_-]{1,25}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid player name");
        // Chess.com usernames are case-insensitive but its API redirects
        // non-canonical casing, and outbound redirects are deliberately refused.
        return username.toLowerCase(java.util.Locale.ROOT);
    }

    private <T> T get(String uri, Class<T> type, Object... arguments) {
        if (!requests.tryAcquire()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chess.com is unavailable");
        try {
            T result = RetryBackoff.execute(
                    () -> restClient.get().uri(uri, arguments).retrieve().body(type),
                    maxRetries + 1,
                    java.time.Duration.ofMillis(retryDelayMillis),
                    this::retryable,
                    Thread::sleep,
                    metrics::chessComRetry);
            if (result == null) {
                metrics.chessComFailure();
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chess.com is unavailable");
            }
            return result;
        } catch (HttpClientErrorException.NotFound absent) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chess.com resource not found");
        } catch (RestClientException unavailable) {
            metrics.chessComFailure();
            if (exceedsResponseLimit(unavailable))
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Chess.com response exceeds the configured limit");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chess.com is unavailable");
        } finally { requests.release(); }
    }

    private boolean retryable(RuntimeException failure) {
        return failure instanceof RestClientException
                && !(failure instanceof HttpClientErrorException)
                && !exceedsResponseLimit(failure);
    }

    private static boolean exceedsResponseLimit(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResponseLimitExceededException) return true;
        }
        return false;
    }

    /** Internal marker: distinguishes an oversized/over-budget body from connectivity failure. */
    private static final class ResponseLimitExceededException extends IOException {
        ResponseLimitExceededException() { super("Upstream response limit exceeded"); }
    }
}
