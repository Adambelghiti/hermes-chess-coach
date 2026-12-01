package com.hermeschesscoach.controller;

import com.hermeschesscoach.service.InvalidPgnException;
import com.hermeschesscoach.service.EngineTimeoutException;
import com.hermeschesscoach.service.ReviewJobException;
import com.hermeschesscoach.dto.ReviewErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.SocketTimeoutException;

@RestControllerAdvice(assignableTypes = {GameReviewController.class, ReviewJobController.class})
public class GameReviewExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GameReviewExceptionHandler.class);

    @ExceptionHandler(ReviewJobException.class)
    public ResponseEntity<ReviewErrorResponse> jobFailure(ReviewJobException exception) {
        return ResponseEntity.status(exception.error().status())
                .cacheControl(CacheControl.noStore()).body(exception.error());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, ResponseStatusException.class})
    public ResponseEntity<ReviewErrorResponse> invalidRequest(Exception exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid review request");
    }

    @ExceptionHandler(InvalidPgnException.class)
    public ResponseEntity<ReviewErrorResponse> invalidPgn() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_PGN", "PGN is malformed or contains illegal moves");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ReviewErrorResponse> unsupportedMediaType() {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "Content type must be application/json");
    }

    @ExceptionHandler({EngineTimeoutException.class, SocketTimeoutException.class})
    public ResponseEntity<ReviewErrorResponse> engineTimeout() {
        return error(HttpStatus.GATEWAY_TIMEOUT, "ENGINE_TIMEOUT", "Chess engine operation timed out");
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<ReviewErrorResponse> engineUnavailable() {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "ENGINE_UNAVAILABLE", "Chess engine is unavailable");
    }

    @ExceptionHandler(InterruptedException.class)
    public ResponseEntity<ReviewErrorResponse> interrupted() {
        Thread.currentThread().interrupt();
        return engineUnavailable();
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ReviewErrorResponse> unexpectedFailure(
            Exception exception, HttpServletRequest request) {
        // Log the class and stack server-side, but never serialize details to the caller.
        LOG.error("Unexpected review failure on {} {}", request.getMethod(),
                request.getRequestURI(), exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unable to review game");
    }

    private ResponseEntity<ReviewErrorResponse> error(HttpStatus status, String code, String message) {
        // Never serialize exception messages, causes, input, or engine paths.
        return ResponseEntity.status(status)
                .body(new ReviewErrorResponse(status.value(), code, message));
    }
}
