package com.fitness.activityservice.controller;

import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.ActivityResponse;
import com.fitness.activityservice.dto.ActivityStatsDTO;
import com.fitness.activityservice.service.ActivityService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Every endpoint is scoped to the caller. X-User-ID is stamped by the gateway from
 * the verified JWT and is required - there is deliberately no unscoped fallback,
 * which previously exposed every user's activities to an anonymous caller.
 */
@RestController
@RequestMapping("/api/activities")
@RequiredArgsConstructor
public class ActivityController {

    private final ActivityService activityService;

    @PostMapping
    public ResponseEntity<ActivityResponse> trackActivity(
            @RequestHeader("X-User-ID") String userId,
            @Valid @RequestBody ActivityRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(activityService.trackActivity(userId, request));
    }

    @GetMapping
    public ResponseEntity<Page<ActivityResponse>> getActivities(
            @RequestHeader("X-User-ID") String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(activityService.getUserActivities(userId, page, size));
    }

    @GetMapping("/stats")
    public ResponseEntity<ActivityStatsDTO> getLiveStats(@RequestHeader("X-User-ID") String userId) {
        return ResponseEntity.ok(activityService.getLiveStats(userId));
    }

    @GetMapping("/{activityId}")
    public ResponseEntity<ActivityResponse> getActivity(
            @RequestHeader("X-User-ID") String userId,
            @PathVariable String activityId) {
        return ResponseEntity.ok(activityService.getActivityById(userId, activityId));
    }
}
