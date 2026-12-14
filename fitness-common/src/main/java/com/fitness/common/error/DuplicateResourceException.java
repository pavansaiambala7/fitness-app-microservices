package com.fitness.common.error;

/** The request would create something that already exists. */
public final class DuplicateResourceException extends FitnessException {

    public DuplicateResourceException(String message) {
        super(ErrorCode.DUPLICATE_RESOURCE, message);
    }
}
