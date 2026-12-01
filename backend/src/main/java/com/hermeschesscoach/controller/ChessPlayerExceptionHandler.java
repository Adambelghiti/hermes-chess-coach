package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.ReviewErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/** Sanitized, consistent error envelope for Chess.com player lookups. */
@RestControllerAdvice(assignableTypes = ChessPlayerController.class)
public class ChessPlayerExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ChessPlayerExceptionHandler.class);

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ReviewErrorResponse> invalidPathValue() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid player request");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ReviewErrorResponse> upstreamFailure(ResponseStatusException exception) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;

        String code;
        String fallback;
        if (status == HttpStatus.BAD_REQUEST) {
            code = "INVALID_REQUEST";
            fallback = "Invalid player request";
        } else if (status == HttpStatus.NOT_FOUND) {
            code = "PLAYER_NOT_FOUND";
            fallback = "Chess.com resource not found";
        } else if (status == HttpStatus.BAD_GATEWAY) {
            code = "UPSTREAM_RESPONSE_TOO_LARGE";
            fallback = "Chess.com response exceeds the configured limit";
        } else if (status == HttpStatus.SERVICE_UNAVAILABLE) {
            code = "UPSTREAM_UNAVAILABLE";
            fallback = "Chess.com is unavailable";
        } else if (status.is4xxClientError()) {
            code = "INVALID_REQUEST";
            fallback = "Invalid player request";
        } else {
            code = "UPSTREAM_ERROR";
            fallback = "Unable to load player data";
        }

        String message = exception.getReason() == null || exception.getReason().isBlank()
                ? fallback : exception.getReason();
        return error(status, code, message);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ReviewErrorResponse> unexpectedFailure(
            Exception exception, HttpServletRequest request) {
        LOG.error("Unexpected player lookup failure on {} {}", request.getMethod(),
                request.getRequestURI(), exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Unable to load player data");
    }

    private ResponseEntity<ReviewErrorResponse> error(
            HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(new ReviewErrorResponse(status.value(), code, message));
    }
}
