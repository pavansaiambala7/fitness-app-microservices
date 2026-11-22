package com.fitness.userservice.service;

import com.fitness.userservice.dto.RegisterRequest;
import com.fitness.userservice.dto.UserProfileRequest;
import com.fitness.userservice.dto.UserResponse;
import com.fitness.userservice.exception.ResourceNotFoundException;
import com.fitness.userservice.model.User;
import com.fitness.userservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private final UserRepository repository;
    private final NutritionCalculator nutritionCalculator;
    private final PasswordEncoder passwordEncoder;

    /**
     * Idempotent provisioning. The gateway calls this on first sight of a Keycloak
     * subject, so a repeat call for the same email must return the existing user
     * rather than fail — but it also back-fills the keycloakId if the account was
     * created locally first.
     */
    @Transactional
    public UserResponse register(RegisterRequest request) {
        User existing = repository.findByEmail(request.getEmail()).orElse(null);

        if (existing != null) {
            if (existing.getKeycloakId() == null && request.getKeycloakId() != null) {
                existing.setKeycloakId(request.getKeycloakId());
                existing = repository.save(existing);
                log.info("Linked existing account {} to Keycloak subject {}", existing.getId(), request.getKeycloakId());
            }
            return toResponse(existing);
        }

        User user = User.builder()
                .email(request.getEmail())
                .keycloakId(request.getKeycloakId())
                // Keycloak-provisioned users have no local credential to store.
                .password(request.getPassword() != null ? passwordEncoder.encode(request.getPassword()) : null)
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .build();

        User saved = repository.save(user);
        log.info("Registered new user {}", saved.getId());
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public UserResponse getUserProfile(String userId) {
        return toResponse(findByAnyId(userId));
    }

    @Transactional
    public UserResponse updateProfile(String userId, UserProfileRequest request) {
        User user = findByAnyId(userId);

        if (request.getFirstName() != null) user.setFirstName(request.getFirstName());
        if (request.getLastName() != null) user.setLastName(request.getLastName());
        if (request.getDateOfBirth() != null) user.setDateOfBirth(request.getDateOfBirth());
        if (request.getGender() != null) user.setGender(request.getGender());
        if (request.getWeightKg() != null) user.setWeightKg(request.getWeightKg());
        if (request.getHeightCm() != null) user.setHeightCm(request.getHeightCm());
        if (request.getActivityLevel() != null) user.setActivityLevel(request.getActivityLevel());
        if (request.getFitnessGoal() != null) user.setFitnessGoal(request.getFitnessGoal());
        if (request.getDailyCalorieGoal() != null) user.setDailyCalorieGoal(request.getDailyCalorieGoal());
        if (request.getDailyStepGoal() != null) user.setDailyStepGoal(request.getDailyStepGoal());

        return toResponse(repository.save(user));
    }

    @Transactional(readOnly = true)
    public boolean existsByUserId(String userId) {
        return repository.existsByKeycloakId(userId) || repository.existsById(userId);
    }

    /**
     * Callers upstream of this service identify users by their Keycloak subject,
     * while rows are keyed by an internal UUID. Accept either so a caller never
     * has to know which one it holds.
     */
    private User findByAnyId(String userId) {
        return repository.findByKeycloakId(userId)
                .or(() -> repository.findById(userId))
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

    private UserResponse toResponse(User user) {
        return UserResponse.builder()
                .id(user.getId())
                .keycloakId(user.getKeycloakId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .dateOfBirth(user.getDateOfBirth())
                .age(nutritionCalculator.calculateAge(user.getDateOfBirth()))
                .gender(user.getGender())
                .weightKg(user.getWeightKg())
                .heightCm(user.getHeightCm())
                .activityLevel(user.getActivityLevel())
                .fitnessGoal(user.getFitnessGoal())
                .dailyStepGoal(user.getDailyStepGoal())
                .nutritionTargets(nutritionCalculator.calculate(user))
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .build();
    }
}
