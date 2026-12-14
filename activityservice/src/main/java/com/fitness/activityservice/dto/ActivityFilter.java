package com.fitness.activityservice.dto;

import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.Intensity;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** Optional list filters, bound from query parameters: {@code ?type=running&from=2026-01-01}. */
public record ActivityFilter(
        ActivityType type,
        Intensity intensity,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

    public static final ActivityFilter NONE = new ActivityFilter(null, null, null, null);
}
