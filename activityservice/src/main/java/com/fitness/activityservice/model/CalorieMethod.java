package com.fitness.activityservice.model;

/** Where a session's calorie figure came from - shown to the user, so an estimate is never passed off as a measurement. */
public enum CalorieMethod {
    /** Supplied by the user or their device. */
    REPORTED,
    /** Keytel et al. (2005) heart-rate regression - needs heart rate, weight, age and sex. */
    HEART_RATE,
    /** MET x bodyweight x duration from the Compendium of Physical Activities. */
    MET
}
