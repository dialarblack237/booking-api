package com.example.booking.exception;

import org.springframework.http.HttpStatus;

/** 403, the caller is not allowed to do this. */
public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
