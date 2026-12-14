package com.fitness.userservice.dto;

import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import jakarta.validation.constraints.Size;

/**
 * Admin search filters, bound from query parameters ({@code ?goal=WEIGHT_LOSS&q=ada}).
 * Spring MVC binds a record through its constructor, matching parameter names to
 * component names. Every filter is optional.
 */
public record UserSearchCriteria(
        FitnessGoal goal,
        ActivityLevel activityLevel,
        @Size(max = 100, message = "Search text must be at most 100 characters") String q) {
}
