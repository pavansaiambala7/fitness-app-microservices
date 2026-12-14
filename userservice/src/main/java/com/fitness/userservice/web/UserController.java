package com.fitness.userservice.web;

import com.fitness.common.web.CurrentUser;
import com.fitness.common.web.ETags;
import com.fitness.common.web.PageResponse;
import com.fitness.common.web.UserContext;
import com.fitness.userservice.dto.MeasurementRequest;
import com.fitness.userservice.dto.Responses.MeasurementResponse;
import com.fitness.userservice.dto.Responses.UserResponse;
import com.fitness.userservice.dto.UpdateProfileRequest;
import com.fitness.userservice.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Profile endpoints. The controller is deliberately thin: bind, validate, delegate, and
 * shape the HTTP response (status, ETag). No business rules live here.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** The caller's profile. The ETag is the row version, for a later conditional PUT. */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@CurrentUser UserContext caller) {
        UserResponse profile = userService.getProfile(caller.userId());
        return ResponseEntity.ok().eTag(ETags.of(profile.version())).body(profile);
    }

    /**
     * Partial update. Send {@code If-Match} with the ETag from GET to be protected from
     * overwriting a concurrent change; omit it for last-write-wins.
     */
    @PutMapping("/me")
    public ResponseEntity<UserResponse> updateMe(@CurrentUser UserContext caller,
                                                 @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
                                                 @Valid @RequestBody UpdateProfileRequest request) {
        UserResponse updated = userService.updateProfile(caller.userId(), request, ifMatch);
        return ResponseEntity.ok().eTag(ETags.of(updated.version())).body(updated);
    }

    /**
     * Constraints placed directly on {@code @RequestParam}s are enforced by Spring MVC
     * (6.1+) without {@code @Validated} on the class; a violation is a 400.
     */
    @GetMapping("/me/measurements")
    public PageResponse<MeasurementResponse> myMeasurements(
            @CurrentUser UserContext caller,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page must not be negative") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "size must be at least 1")
            @Max(value = 100, message = "size must be at most 100") int size) {
        return userService.getMeasurements(caller.userId(), page, size);
    }

    @PostMapping("/me/measurements")
    public ResponseEntity<MeasurementResponse> addMeasurement(@CurrentUser UserContext caller,
                                                              @Valid @RequestBody MeasurementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.addMeasurement(caller.userId(), request));
    }

    /**
     * Another user's profile. Used service-to-service (the activity and AI services, holding
     * a client-credentials token with the SERVICE role) and by admins. A regular user may
     * only read their own - {@code #userId} in the SpEL refers to the method parameter,
     * {@code authentication.name} to the token subject.
     */
    @GetMapping("/{userId}")
    @PreAuthorize("hasRole('SERVICE') or hasRole('ADMIN') or #userId == authentication.name")
    public UserResponse byId(@PathVariable String userId) {
        return userService.getProfile(userId);
    }
}
