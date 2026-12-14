package com.fitness.activityservice.validation;

import jakarta.validation.groups.Default;

/**
 * Validation group for creating a session. Extending {@link Default} means validating with
 * this group also runs every constraint that names no group at all - so only the rules that
 * differ between create and update need a {@code groups} attribute.
 */
public interface OnCreate extends Default {
}
