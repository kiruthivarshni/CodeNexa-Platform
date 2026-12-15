package com.codenexa.user.service;

import com.codenexa.common.exception.ApiException;
import com.codenexa.user.dto.UserResponse;
import com.codenexa.user.entity.User;
import com.codenexa.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserResponse getByEmail(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "User not found."));

        return UserResponse.from(user);
    }
}