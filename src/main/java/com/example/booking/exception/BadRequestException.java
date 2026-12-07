package com.example.booking.exception;

import org.springframework.http.HttpStatus;

/** 400, the request is invalid. */
public class BadRequestException extends ApiException {

    public BadRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
