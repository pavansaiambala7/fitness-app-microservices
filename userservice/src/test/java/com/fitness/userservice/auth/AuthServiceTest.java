package com.fitness.userservice.auth;

import com.fitness.common.autoconfigure.FitnessSecurityProperties;
import com.fitness.common.error.DuplicateResourceException;
import com.fitness.common.security.TokenIssuer;
import com.fitness.userservice.auth.AuthDtos.AuthResponse;
import com.fitness.userservice.auth.AuthDtos.LoginRequest;
import com.fitness.userservice.auth.AuthDtos.RegisterRequest;
import com.fitness.userservice.model.User;
import com.fitness.userservice.repository.UserRepository;
import com.fitness.userservice.service.NutritionCalculator;
import com.fitness.userservice.service.UserMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String SECRET = "dGVzdC1vbmx5LXNlY3JldC1uZXZlci11c2Utb3V0c2lkZS10ZXN0cy0wMTIzNDU2Nzg5";
    private static final SecretKey KEY = new SecretKeySpec(Base64.getDecoder().decode(SECRET), "HmacSHA256");

    @Mock
    private UserRepository users;

    /** Cost 4 instead of 12: the algorithm is the same, the tests are fast. */
    private final PasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));
    private AuthService auth;

    @BeforeEach
    void setUp() {
        FitnessSecurityProperties security = new FitnessSecurityProperties(
                new FitnessSecurityProperties.Jwt(SECRET, "fitness-platform", Duration.ofHours(1), Duration.ofMinutes(5)),
                List.of());
        TokenIssuer issuer = new TokenIssuer(new NimbusJwtEncoder(new ImmutableSecret<>(KEY)), "fitness-platform",
                Clock.systemUTC());
        auth = new AuthService(users, encoder, issuer, new UserMapper(new NutritionCalculator(Clock.systemUTC())),
                security);
    }

    private static Jwt decode(String token) {
        return NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build().decode(token);
    }

    @Test
    @DisplayName("Registering stores a BCrypt hash, never the password, and normalises the email")
    void registerHashesPassword() {
        given(users.saveAndFlush(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));

        AuthResponse response = auth.register(new RegisterRequest("  Ada@Example.COM ", "s3cretpass", "Ada", null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("ada@example.com");
        assertThat(saved.getValue().getPasswordHash()).startsWith("$2a$").doesNotContain("s3cretpass");
        assertThat(encoder.matches("s3cretpass", saved.getValue().getPasswordHash())).isTrue();

        Jwt token = decode(response.token());
        assertThat(token.getSubject()).isEqualTo(saved.getValue().getId());
        assertThat(token.getClaimAsStringList("roles")).containsExactly("USER");
        assertThat(token.getClaimAsString("email")).isEqualTo("ada@example.com");
        assertThat(response.tokenType()).isEqualTo("Bearer");
    }

    @Test
    @DisplayName("A taken email is a 409, and nothing is saved")
    void duplicateEmail() {
        given(users.existsByEmail("ada@example.com")).willReturn(true);

        assertThatThrownBy(() -> auth.register(new RegisterRequest("ada@example.com", "s3cretpass", null, null)))
                .isInstanceOf(DuplicateResourceException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("The right password yields a token for the stored user")
    void loginSucceeds() {
        User ada = new User("u-1", "ada@example.com", encoder.encode("s3cretpass"), "Ada", null);
        given(users.findByEmail("ada@example.com")).willReturn(Optional.of(ada));

        AuthResponse response = auth.login(new LoginRequest("ADA@example.com", "s3cretpass"));

        assertThat(decode(response.token()).getSubject()).isEqualTo("u-1");
    }

    @Test
    @DisplayName("A wrong password and an unknown email get the same answer")
    void sameAnswerForBothFailures() {
        User ada = new User("u-1", "ada@example.com", encoder.encode("s3cretpass"), "Ada", null);
        given(users.findByEmail("ada@example.com")).willReturn(Optional.of(ada));
        given(users.findByEmail("nobody@example.com")).willReturn(Optional.empty());

        assertThatThrownBy(() -> auth.login(new LoginRequest("ada@example.com", "wrong-pass1")))
                .isInstanceOf(BadCredentialsException.class).hasMessage(AuthService.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> auth.login(new LoginRequest("nobody@example.com", "wrong-pass1")))
                .isInstanceOf(BadCredentialsException.class).hasMessage(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    @DisplayName("An unknown email still costs one BCrypt comparison, so timing reveals nothing")
    void unknownEmailStillHashes() {
        given(users.findByEmail("nobody@example.com")).willReturn(Optional.empty());

        assertThatThrownBy(() -> auth.login(new LoginRequest("nobody@example.com", "whatever1")));

        verify(encoder).matches(org.mockito.ArgumentMatchers.eq("whatever1"), any());
    }

    @Test
    @DisplayName("The password never appears in a request's toString")
    void passwordNotPrinted() {
        assertThat(new RegisterRequest("a@b.c", "s3cretpass", null, null).toString()).doesNotContain("s3cretpass");
        assertThat(new LoginRequest("a@b.c", "s3cretpass").toString()).doesNotContain("s3cretpass");
    }
}
