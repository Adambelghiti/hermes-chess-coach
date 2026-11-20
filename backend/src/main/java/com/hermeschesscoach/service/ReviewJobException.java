package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ReviewErrorResponse;

public class ReviewJobException extends RuntimeException {
    private final ReviewErrorResponse error;

    public ReviewJobException(ReviewErrorResponse error) {
        super(error.message());
        this.error = error;
    }

    public ReviewErrorResponse error() {
        return error;
    }
}
