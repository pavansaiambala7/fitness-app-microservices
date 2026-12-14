package com.fitness.activityservice.repository;

/**
 * Projection for {@link ActivityRepository#totals}. JPQL {@code SUM} over an integer column is
 * typed {@code Long}, so the components are {@code Long} - the constructor expression must
 * match the query's result types.
 */
public record StatsTotals(Long sessions, Long calories, Long minutes,
                          Long caloriesToday, Long caloriesThisWeek, Long stepsToday) {
}
