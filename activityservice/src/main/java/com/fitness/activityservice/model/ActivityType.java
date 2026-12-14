package com.fitness.activityservice.model;

/**
 * Activity catalogue.
 *
 * <p>Each constant carries its MET (Metabolic Equivalent of Task) value from the 2011
 * Compendium of Physical Activities - one MET is the energy cost of sitting quietly, about
 * 3.5 ml O2 per kg per minute - plus the rules that differ by type. Keeping that data and
 * behaviour on the enum means validation, estimation and the UI all read one source of
 * truth instead of scattered {@code if (type == RUNNING || type == WALKING ...)} checks.
 */
public enum ActivityType {

    //            MET   distance  sets
    RUNNING(9.8, true, false),
    WALKING(3.5, true, false),
    CYCLING(7.5, true, false),
    SWIMMING(7.0, true, false),
    WEIGHT_TRAINING(5.0, false, true),
    YOGA(3.0, false, false),
    HIIT(8.0, false, true),
    CARDIO(6.5, true, false),
    STRETCHING(2.3, false, false),
    OTHER(4.0, true, true);

    private final double baseMet;
    private final boolean tracksDistance;
    private final boolean tracksSets;

    ActivityType(double baseMet, boolean tracksDistance, boolean tracksSets) {
        this.baseMet = baseMet;
        this.tracksDistance = tracksDistance;
        this.tracksSets = tracksSets;
    }

    public double baseMet() {
        return baseMet;
    }

    /** Whether a distance is meaningful - "5 km of yoga" is a data-entry error. */
    public boolean tracksDistance() {
        return tracksDistance;
    }

    /** Whether the session can carry exercise sets (reps x weight). */
    public boolean tracksSets() {
        return tracksSets;
    }
}
