package com.fitness.activityservice.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** One set within a session. {@code weightKg} is omitted for bodyweight work. */
public record ExerciseSetRequest(
        @NotNull(message = "exerciseId is required") Long exerciseId,
        @NotNull(message = "setNumber is required") @Min(1) @Max(100) Integer setNumber,
        @NotNull(message = "reps is required") @Min(1) @Max(1000) Integer reps,
        @PositiveOrZero @Max(1000) Double weightKg,
        @DecimalMin("1.0") @DecimalMax("10.0") Double rpe) {
}
