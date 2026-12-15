package com.codenexa.auth.service;

import com.codenexa.auth.dto.AuthResponse;
import com.codenexa.auth.dto.LoginRequest;
import com.codenexa.auth.dto.RegisterRequest;
import com.codenexa.auth.security.JwtService;
import com.codenexa.common.exception.ApiException;
import com.codenexa.user.dto.UserResponse;
import com.codenexa.user.entity.User;
import com.codenexa.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, LoginAttemptService loginAttemptService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
    }

    public UserResponse register(RegisterRequest request) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Passwords do not match.");
        }
        if (tooLongForBcrypt(request.password())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password is too long.");
        }
        String email = normalize(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }
        User user = new User(request.name().trim(), email, passwordEncoder.encode(request.password()));
        try {
            userRepository.save(user);
        } catch (DataIntegrityViolationException ex) {
            // two people registering the same email at the same moment
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }
        return UserResponse.from(user);
    }

    public AuthResponse login(LoginRequest request) {
        String email = normalize(request.email());
        loginAttemptService.checkNotLocked(email);

        User user = userRepository.findByEmail(email).orElse(null);
        boolean valid = user != null
                && !tooLongForBcrypt(request.password())
                && passwordEncoder.matches(request.password(), user.getPasswordHash());

        if (!valid) {
            loginAttemptService.recordFailure(email);
            // same message for "no such user" and "wrong password"
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        }
        loginAttemptService.reset(email);
        String token = jwtService.generateToken(user.getEmail());
        return new AuthResponse(token, "Bearer", jwtService.getExpirationSeconds(), UserResponse.from(user));
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private boolean tooLongForBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }
}