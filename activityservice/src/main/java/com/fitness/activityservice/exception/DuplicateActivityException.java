package com.fitness.activityservice.exception;

public class DuplicateActivityException extends RuntimeException {
    public DuplicateActivityException(String message) {
        super(message);
    }
}
