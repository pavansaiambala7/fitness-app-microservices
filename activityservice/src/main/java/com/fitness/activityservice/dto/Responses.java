package com.fitness.activityservice.dto;

import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.CalorieMethod;
import com.fitness.activityservice.model.Intensity;
import com.fitness.activityservice.model.MuscleGroup;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Outbound shapes, all immutable records. Field names match what the dashboard already reads. */
public final class Responses {

    private Responses() {
    }

    public record ActivityResponse(
            String id,
            String userId,
            ActivityType type,
            int duration,
            int caloriesBurned,
            boolean caloriesEstimated,
            CalorieMethod calorieMethod,
            Intensity intensity,
            Integer stepsCount,
            Integer averageHeartRate,
            Double distanceKm,
            LocalDateTime startTime,
            Map<String, Object> additionalMetrics,
            List<ExerciseSetResponse> sets,
            double volumeLoadKg,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record ExerciseSetResponse(
            String id,
            Long exerciseId,
            String exerciseName,
            MuscleGroup muscleGroup,
            int setNumber,
            int reps,
            Double weightKg,
            Double rpe) {
    }

    public record ExerciseResponse(Long id, String name, MuscleGroup muscleGroup, String equipment) {
    }

    public record TypeBreakdown(String type, long sessions, long totalCalories, long totalMinutes) {
    }

    /**
     * Dashboard statistics. Deliberately has no "generated at" timestamp: the body is then a
     * pure function of the data, so its ETag is stable and an unchanged poll costs a 304.
     */
    public record ActivityStats(
            long totalWorkouts,
            long totalCaloriesBurned,
            long totalDurationMinutes,
            int activeStreakDays,
            int longestStreakDays,
            double averageCaloriesPerSession,
            double averageDurationMinutes,
            long caloriesBurnedToday,
            long caloriesBurnedThisWeek,
            long stepsToday,
            Integer dailyCalorieGoal,
            Double dailyGoalProgress,
            List<TypeBreakdown> breakdownByType,
            Map<String, Long> caloriesByDayLast7Days) {
    }

    public record ImportReport(int imported, int skippedDuplicates, List<RowError> rejected) {

        public record RowError(int line, String message) {
        }
    }
}
