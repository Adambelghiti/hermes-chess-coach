package com.hermeschesscoach.controller;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;

/** Bounds JSON bytes before Jackson allocation, including requests without Content-Length. */
@Component
public class ReviewBodyLimitFilter extends OncePerRequestFilter {
    public static final String STARTED_NANOS = ReviewBodyLimitFilter.class.getName() + ".startedNanos";
    private static final Set<String> REVIEW_PATHS = Set.of("/api/reviews/analyze", "/api/reviews/jobs");
    private final int maxBytes;
    private final Semaphore readers;
    private volatile MeterRegistry metrics;

    @Autowired(required = false)
    public void observe(MeterRegistry registry) { metrics = registry; }

    public ReviewBodyLimitFilter(@Value("${review.http.max-body-bytes:65536}") int maxBytes,
                                @Value("${review.http.body-readers:16}") int readers) {
        if (maxBytes < 1 || maxBytes == Integer.MAX_VALUE || readers < 1)
            throw new IllegalArgumentException("Review HTTP limits must be positive and bounded");
        this.maxBytes = maxBytes;
        this.readers = new Semaphore(readers);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !isReviewSubmission(request);
    }

    public static boolean isReviewSubmission(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) return false;
        try {
            String uri = request.getRequestURI();
            String context = request.getContextPath();
            if (!context.isEmpty() && uri.startsWith(context)) uri = uri.substring(context.length());
            // Decode and normalize exactly like the router, so an encoded or
            // matrix-parameter variant cannot skip the body cap.
            return REVIEW_PATHS.contains(normalize(uri));
        } catch (IllegalArgumentException malformed) {
            return true; // malformed path: still bound the bytes before rejecting it
        }
    }

    /** Decodes, drops matrix parameters and resolves dot segments. */
    private static String normalize(String rawPath) {
        List<String> segments = new ArrayList<>();
        for (String segment : UriUtils.decode(rawPath, StandardCharsets.UTF_8).split("/", -1)) {
            int parameters = segment.indexOf(';');
            if (parameters >= 0) segment = segment.substring(0, parameters);
            if (segment.isEmpty() || segment.equals(".")) continue;
            if (segment.equals("..")) {
                if (!segments.isEmpty()) segments.removeLast();
            } else {
                segments.add(segment);
            }
        }
        return "/" + String.join("/", segments);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getAttribute(STARTED_NANOS) == null) request.setAttribute(STARTED_NANOS, System.nanoTime());
        if (request.getContentLengthLong() > maxBytes) {
            reject(response, 413, "REVIEW_BODY_TOO_LARGE", "Review request body is too large");
            return;
        }
        if (!readers.tryAcquire()) {
            reject(response, 503, "REVIEW_UNAVAILABLE", "Review requests are unavailable");
            return;
        }
        try {
            byte[] body;
            try { body = request.getInputStream().readNBytes(maxBytes + 1); }
            catch (IOException error) {
                reject(response, 400, "INVALID_REQUEST", "Invalid review request");
                return;
            }
            if (body.length > maxBytes) {
                reject(response, 413, "REVIEW_BODY_TOO_LARGE", "Review request body is too large");
                return;
            }
            ByteArrayInputStream bytes = new ByteArrayInputStream(body);
            ServletInputStream input = new ServletInputStream() {
                @Override public int read() { return bytes.read(); }
                @Override public int read(byte[] b, int off, int len) { return bytes.read(b, off, len); }
                @Override public boolean isFinished() { return bytes.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("Review JSON is read in blocking mode before async processing");
                }
            };
            chain.doFilter(new HttpServletRequestWrapper(request) {
                @Override public ServletInputStream getInputStream() { return input; }
                @Override public BufferedReader getReader() {
                    return new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
                }
            }, response);
        } finally { readers.release(); }
    }

    private void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
        if (metrics != null) metrics.counter("hermes.http.body.rejected", "code", code).increment();
        response.setStatus(status);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + code
                + "\",\"message\":\"" + message + "\"}");
    }
}
