package com.fitness.common.error;

/**
 * The request is well-formed and valid field by field, but breaks a domain rule
 * (HTTP 422). Bean Validation covers the "is this field well-formed" questions; this
 * covers the ones that need state, such as "this exercise id is not in the catalogue".
 */
public final class BusinessRuleException extends FitnessException {

    public BusinessRuleException(String message) {
        super(ErrorCode.BUSINESS_RULE_VIOLATION, message);
    }
}
