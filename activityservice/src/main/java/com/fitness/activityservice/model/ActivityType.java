package com.fitness.activityservice.model;

/**
 * Activity catalogue with MET (Metabolic Equivalent of Task) values taken from
 * the 2011 Compendium of Physical Activities. One MET is the energy cost of
 * sitting quietly (~3.5 ml O2/kg/min), so MET is what lets us estimate energy
 * expenditure from duration and bodyweight alone.
 */
public enum ActivityType {
    RUNNING(9.8),
    WALKING(3.5),
    CYCLING(7.5),
    SWIMMING(7.0),
    WEIGHT_TRAINING(5.0),
    YOGA(3.0),
    HIIT(8.0),
    CARDIO(6.5),
    STRETCHING(2.3),
    OTHER(4.0);

    private final double baseMet;

    ActivityType(double baseMet) {
        this.baseMet = baseMet;
    }

    public double getBaseMet() {
        return baseMet;
    }
}
