package com.fitness.activityservice.calories;

/**
 * One way of estimating the energy cost of a session - the <em>strategy</em> pattern.
 *
 * <p>{@link CalorieEstimationService} receives every implementation as a
 * {@code List<CalorieEstimator>} injected by Spring, sorted by {@code @Order}, and uses the
 * first that {@link #supports} the input. Adding a method means adding a bean; nothing that
 * selects between them changes.
 *
 * <p>The interface is {@code sealed}: the set of estimators is a deliberate, reviewed list,
 * not an open extension point.
 */
public sealed interface CalorieEstimator permits HeartRateCalorieEstimator, MetCalorieEstimator {

    boolean supports(EstimationInput input);

    CalorieEstimate estimate(EstimationInput input);
}
