package com.codenexa.auth.dto;

import com.codenexa.user.dto.UserResponse;

public record AuthResponse(String token, String tokenType, long expiresInSeconds, UserResponse user) {}