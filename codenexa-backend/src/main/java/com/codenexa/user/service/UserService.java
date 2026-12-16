
package com.codenexa.user.service;

import com.codenexa.common.exception.ApiException;
import com.codenexa.user.dto.ChangePasswordRequest;
import com.codenexa.user.dto.UpdateProfileRequest;
import com.codenexa.user.dto.UserResponse;
import com.codenexa.user.entity.User;
import com.codenexa.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public UserResponse getByEmail(String email) {
        return UserResponse.from(findUser(email));
    }

    public UserResponse updateName(String email, UpdateProfileRequest request) {
        User user = findUser(email);
        user.changeName(request.name().trim());
        return UserResponse.from(userRepository.save(user));
    }

    public void changePassword(String email, ChangePasswordRequest request) {
        User user = findUser(email);

        // 400 (not 401): the frontend treats 401 as "session expired" and would log the user out
        if (tooLong(request.currentPassword())
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Current password is incorrect.");
        }
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "New passwords do not match.");
        }
        if (tooLong(request.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password is too long.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "New password must be different from the current one.");
        }
        user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "User not found."));
    }

    private boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }
}
