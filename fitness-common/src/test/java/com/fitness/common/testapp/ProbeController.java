package com.fitness.common.testapp;

import com.fitness.common.error.PreconditionFailedException;
import com.fitness.common.error.ResourceNotFoundException;
import com.fitness.common.web.CurrentUser;
import com.fitness.common.web.UserContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** One endpoint per behaviour of the shared contract under test. */
@RestController
@RequestMapping("/api/probe")
class ProbeController {

    record Body(@NotBlank(message = "name is required") String name,
                @Email(message = "email must be valid") String email) {
    }

    @GetMapping("/me")
    UserContext me(@CurrentUser UserContext user) {
        return user;
    }

    @GetMapping("/public")
    String publicEndpoint() {
        return "open";
    }

    @GetMapping("/missing")
    void missing() {
        throw new ResourceNotFoundException("Thing", 9);
    }

    @GetMapping("/stale")
    void stale() {
        throw new PreconditionFailedException("Thing", 4);
    }

    @GetMapping("/race")
    void race() {
        throw new OptimisticLockingFailureException("row was updated by another transaction");
    }

    @PostMapping("/echo")
    Body echo(@Valid @RequestBody Body body) {
        return body;
    }

    @GetMapping("/page")
    int page(@RequestParam @Max(value = 100, message = "size must be at most 100") int size) {
        return size;
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    String admin() {
        return "secret";
    }

    @GetMapping("/boom")
    void boom() {
        throw new IllegalStateException("jdbc:postgresql://db-prod-7:5432 pool exhausted");
    }
}
