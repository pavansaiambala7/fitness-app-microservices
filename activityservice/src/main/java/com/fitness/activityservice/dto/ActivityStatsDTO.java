package com.fitness.activityservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActivityStatsDTO {
    private Long totalWorkouts;
    private Long totalCaloriesBurned;
    private Long totalDurationMinutes;

    /** Consecutive calendar days with at least one logged session, ending today or yesterday. */
    private Integer activeStreakDays;
    private Integer longestStreakDays;

    private Double averageCaloriesPerSession;
    private Double averageDurationMinutes;

    private Long caloriesBurnedToday;
    private Long caloriesBurnedThisWeek;
    private Long stepsToday;

    /** Today's burn as a fraction of the user's daily calorie goal, 0.0-1.0+. Null when no goal is set. */
    private Double dailyGoalProgress;
    private Integer dailyCalorieGoal;

    private List<TypeBreakdownDTO> breakdownByType;
    private Map<String, Long> caloriesByDayLast7Days;

    private Long lastRefreshedTimestamp;
}
