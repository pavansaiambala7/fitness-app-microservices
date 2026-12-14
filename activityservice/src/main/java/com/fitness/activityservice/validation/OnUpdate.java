package com.fitness.activityservice.validation;

import jakarta.validation.groups.Default;

/** Validation group for a partial update: fields required on create may be omitted. */
public interface OnUpdate extends Default {
}
