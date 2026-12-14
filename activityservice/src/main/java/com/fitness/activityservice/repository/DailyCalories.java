package com.fitness.activityservice.repository;

import java.time.LocalDate;

/** Projection for {@link ActivityRepository#dailyCalories}. */
public record DailyCalories(LocalDate day, Long calories) {
}
