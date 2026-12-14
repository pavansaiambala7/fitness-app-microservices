package com.fitness.userservice.model;

/**
 * Physical Activity Level (PAL) multipliers applied to BMR to derive TDEE.
 * Values follow the Harris-Benedict / Mifflin-St Jeor activity factors used
 * by mainstream fitness trackers.
 */
public enum ActivityLevel {
    SEDENTARY(1.2),          // desk job, little or no exercise
    LIGHTLY_ACTIVE(1.375),   // light exercise 1-3 days/week
    MODERATELY_ACTIVE(1.55), // moderate exercise 3-5 days/week
    VERY_ACTIVE(1.725),      // hard exercise 6-7 days/week
    EXTRA_ACTIVE(1.9);       // physical job or twice-daily training

    private final double multiplier;

    ActivityLevel(double multiplier) {
        this.multiplier = multiplier;
    }

    public double getMultiplier() {
        return multiplier;
    }
}
