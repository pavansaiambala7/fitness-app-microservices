package com.fitness.userservice.auth;

import com.fitness.common.autoconfigure.FitnessSecurityProperties;
import com.fitness.common.error.DuplicateResourceException;
import com.fitness.common.security.TokenIssuer;
import com.fitness.userservice.audit.Auditable;
import com.fitness.userservice.auth.AuthDtos.AuthResponse;
import com.fitness.userservice.auth.AuthDtos.LoginRequest;
import com.fitness.userservice.auth.AuthDtos.RegisterRequest;
import com.fitness.userservice.model.User;
import com.fitness.userservice.repository.UserRepository;
import com.fitness.userservice.service.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Registration and login. The user service is the platform's identity provider: it checks
 * the password and signs the token every other service trusts.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    static final String INVALID_CREDENTIALS = "Invalid email or password.";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenIssuer tokenIssuer;
    private final UserMapper mapper;
    private final FitnessSecurityProperties security;

    /**
     * A real BCrypt hash of a random string, computed once. Checked against when the email is
     * unknown - see {@link #login}.
     */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, TokenIssuer tokenIssuer,
                       UserMapper mapper, FitnessSecurityProperties security) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
        this.mapper = mapper;
        this.security = security;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Creates the account and signs the user in. The email is normalised (trimmed, lower-cased)
     * so "Ada@Example.com" and "ada@example.com" are one account. The existence check gives a
     * clear 409; the unique constraint is what holds under concurrency - its violation becomes
     * a 409 too.
     */
    @Auditable("USER_REGISTERED")
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalise(request.email());
        if (users.existsByEmail(email)) {
            throw new DuplicateResourceException("An account with this email already exists.");
        }
        User user = users.saveAndFlush(new User(UUID.randomUUID().toString(), email,
                passwordEncoder.encode(request.password()), trimToNull(request.firstName()),
                trimToNull(request.lastName())));
        log.info("Registered user {}", user.getId());
        return issueFor(user);
    }

    /**
     * Checks the password and issues a token.
     *
     * <h2>One answer for both failures</h2>
     * "No such email" and "wrong password" produce the same message, so the endpoint cannot be
     * used to discover which emails have accounts.
     *
     * <h2>Constant work</h2>
     * The same message is not enough: if an unknown email returned at once while a known one
     * spent ~100 ms in BCrypt, the response time alone would reveal which emails exist. So an
     * unknown email is checked against a dummy hash, and both paths cost one BCrypt comparison.
     */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        Optional<User> found = users.findByEmail(normalise(request.email()));
        String hash = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean matches = hash != null && passwordEncoder.matches(request.password(), hash);
        if (found.isEmpty() || !matches) {
            throw new BadCredentialsException(INVALID_CREDENTIALS);
        }
        return issueFor(found.get());
    }

    private AuthResponse issueFor(User user) {
        Map<String, Object> claims = new java.util.HashMap<>();
        claims.put("email", user.getEmail());
        claims.put("firstName", user.getFirstName());
        claims.put("lastName", user.getLastName());
        TokenIssuer.IssuedToken token = tokenIssuer.issue(user.getId(), List.of(user.getRole().name()), claims,
                security.jwt().userTokenTtl());
        return AuthResponse.bearer(token.value(), token.expiresAt(), mapper.toResponse(user));
    }

    static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
