package com.fitness.userservice.web;

import com.fitness.common.web.PageResponse;
import com.fitness.userservice.dto.Responses.AuditEntryResponse;
import com.fitness.userservice.dto.Responses.UserSummary;
import com.fitness.userservice.dto.UserSearchCriteria;
import com.fitness.userservice.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative reads. {@code @PreAuthorize} on the class applies to every method; Spring
 * Security wraps the controller in a proxy that evaluates it before each call.
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final UserService userService;

    public AdminController(UserService userService) {
        this.userService = userService;
    }

    /** {@code GET /api/admin/users?goal=WEIGHT_LOSS&activityLevel=SEDENTARY&q=ada&page=0&size=20} */
    @GetMapping("/users")
    public PageResponse<UserSummary> searchUsers(
            @Valid UserSearchCriteria criteria,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return userService.search(criteria, page, size);
    }

    @GetMapping("/users/{userId}/audit")
    public PageResponse<AuditEntryResponse> auditTrail(
            @PathVariable String userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return userService.auditTrail(userId, page, size);
    }
}
