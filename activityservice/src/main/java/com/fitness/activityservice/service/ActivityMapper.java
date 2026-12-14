package com.fitness.activityservice.service;

import com.fitness.activityservice.dto.Responses.ActivityResponse;
import com.fitness.activityservice.dto.Responses.ExerciseResponse;
import com.fitness.activityservice.dto.Responses.ExerciseSetResponse;
import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.CalorieMethod;
import com.fitness.activityservice.model.Exercise;
import com.fitness.activityservice.model.ExerciseSet;
import com.fitness.common.messaging.ActivityLoggedMessage;
import org.springframework.stereotype.Component;

import java.util.List;

/** Entity to DTO and entity to message conversion. Called inside transactions only. */
@Component
public class ActivityMapper {

    public ActivityResponse toResponse(Activity activity) {
        List<ExerciseSetResponse> sets = activity.getSets().stream().map(this::toResponse).toList();
        return new ActivityResponse(
                activity.getId(),
                activity.getUserId(),
                activity.getType(),
                activity.getDurationMinutes(),
                activity.getCaloriesBurned(),
                activity.getCalorieMethod() != CalorieMethod.REPORTED,
                activity.getCalorieMethod(),
                activity.getIntensity(),
                activity.getStepsCount(),
                activity.getAverageHeartRate(),
                activity.getDistanceKm(),
                activity.getStartTime(),
                activity.getAdditionalMetrics(),
                sets,
                round1(activity.volumeLoadKg()),
                activity.getVersion() != null ? activity.getVersion() : 0L,
                activity.getCreatedAt(),
                activity.getUpdatedAt());
    }

    public ExerciseSetResponse toResponse(ExerciseSet set) {
        Exercise exercise = set.getExercise();
        return new ExerciseSetResponse(set.getId(), exercise.getId(), exercise.getName(), exercise.getMuscleGroup(),
                set.getSetNumber(), set.getReps(), set.getWeightKg(), set.getRpe());
    }

    public ExerciseResponse toResponse(Exercise exercise) {
        return new ExerciseResponse(exercise.getId(), exercise.getName(), exercise.getMuscleGroup(),
                exercise.getEquipment());
    }

    public ActivityLoggedMessage toMessage(Activity activity) {
        return new ActivityLoggedMessage(
                activity.getId(),
                activity.getUserId(),
                activity.getType().name(),
                activity.getDurationMinutes(),
                activity.getCaloriesBurned(),
                activity.getCalorieMethod() != CalorieMethod.REPORTED,
                activity.getCalorieMethod().name(),
                activity.getIntensity().name(),
                activity.getAverageHeartRate(),
                activity.getDistanceKm(),
                activity.getStepsCount(),
                activity.getSets().isEmpty() ? null : round1(activity.volumeLoadKg()),
                activity.getStartTime(),
                activity.getAdditionalMetrics());
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
