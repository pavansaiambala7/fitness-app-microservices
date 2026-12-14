package com.fitness.activityservice.model;

/** Scales the activity's base MET. */
public enum Intensity {
    LOW(0.75),
    MODERATE(1.0),
    HIGH(1.3);

    private final double metMultiplier;

    Intensity(double metMultiplier) {
        this.metMultiplier = metMultiplier;
    }

    public double metMultiplier() {
        return metMultiplier;
    }
}
