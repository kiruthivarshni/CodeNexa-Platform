package com.codenexa.common.exception;

import org.springframework.http.HttpStatus;

/** A deliberate error with an HTTP status and a safe message for the user. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}