package com.ragapi.administration.common;

/** The request is valid but clashes with stored data (HTTP 409), e.g. a code that already exists. */
public class AdminConflictException extends RuntimeException {
    public AdminConflictException(String message) {
        super(message);
    }
}
