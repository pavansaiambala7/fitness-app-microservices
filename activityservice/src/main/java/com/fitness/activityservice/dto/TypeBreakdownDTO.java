package com.fitness.activityservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TypeBreakdownDTO {
    private String type;
    private Long sessions;
    private Long totalCalories;
    private Long totalMinutes;
}
