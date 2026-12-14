package com.fitness.userservice.model;

/**
 * Calorie delta applied to TDEE, and the protein target (g per kg bodyweight)
 * appropriate for each goal.
 */
public enum FitnessGoal {
    WEIGHT_LOSS(-500, 2.0),
    MAINTENANCE(0, 1.6),
    MUSCLE_GAIN(350, 2.0),
    ENDURANCE(150, 1.6),
    RECOMPOSITION(-200, 2.2);

    private final int calorieDelta;
    private final double proteinGramsPerKg;

    FitnessGoal(int calorieDelta, double proteinGramsPerKg) {
        this.calorieDelta = calorieDelta;
        this.proteinGramsPerKg = proteinGramsPerKg;
    }

    public int getCalorieDelta() {
        return calorieDelta;
    }

    public double getProteinGramsPerKg() {
        return proteinGramsPerKg;
    }
}
