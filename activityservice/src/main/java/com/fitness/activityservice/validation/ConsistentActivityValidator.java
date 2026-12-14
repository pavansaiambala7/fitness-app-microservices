package com.fitness.activityservice.validation;

import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.ExerciseSetRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Implements {@link ConsistentActivity}. Each broken rule is reported against the field it
 * concerns ({@code addPropertyNode}), so the client sees {@code fieldErrors.distanceKm}
 * rather than one anonymous object-level message.
 */
public class ConsistentActivityValidator implements ConstraintValidator<ConsistentActivity, ActivityRequest> {

    @Override
    public boolean isValid(ActivityRequest request, ConstraintValidatorContext context) {
        if (request == null || request.type() == null) {
            return true; // nothing to cross-check; @NotNull reports a missing type on create
        }
        context.disableDefaultConstraintViolation();
        boolean valid = true;

        if (request.distanceKm() != null && request.distanceKm() > 0 && !request.type().tracksDistance()) {
            valid = violation(context, "distanceKm", "A distance does not apply to " + request.type());
        }
        if (request.sets() != null && !request.sets().isEmpty()) {
            if (!request.type().tracksSets()) {
                valid = violation(context, "sets", "Exercise sets do not apply to " + request.type());
            }
            Set<Integer> seen = new HashSet<>();
            boolean duplicate = request.sets().stream()
                    .filter(Objects::nonNull)
                    .map(ExerciseSetRequest::setNumber)
                    .filter(Objects::nonNull)
                    .anyMatch(number -> !seen.add(number)); // Set.add returns false for a repeat
            if (duplicate) {
                valid = violation(context, "sets", "Set numbers must be unique within a session");
            }
        }
        return valid;
    }

    private static boolean violation(ConstraintValidatorContext context, String property, String message) {
        context.buildConstraintViolationWithTemplate(message).addPropertyNode(property).addConstraintViolation();
        return false;
    }
}
