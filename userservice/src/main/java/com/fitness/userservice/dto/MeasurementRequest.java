package com.fitness.userservice.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** A new weigh-in. {@code measuredAt} defaults to now when omitted. */
public record MeasurementRequest(
        @NotNull(message = "Weight is required")
        @DecimalMin(value = "20.0", message = "{fitness.user.weight.min}")
        @DecimalMax(value = "400.0", message = "{fitness.user.weight.max}") Double weightKg,
        @DecimalMin(value = "3.0", message = "{fitness.measurement.bodyFat.range}")
        @DecimalMax(value = "70.0", message = "{fitness.measurement.bodyFat.range}") Double bodyFatPercent,
        @DecimalMin(value = "40.0", message = "{fitness.measurement.waist.range}")
        @DecimalMax(value = "250.0", message = "{fitness.measurement.waist.range}") Double waistCm,
        @PastOrPresent(message = "{fitness.measurement.measuredAt.past}") Instant measuredAt,
        @Size(max = 500, message = "{fitness.measurement.notes.size}") String notes) {
}
