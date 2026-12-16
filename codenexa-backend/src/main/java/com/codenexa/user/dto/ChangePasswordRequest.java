
package com.codenexa.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "Enter your current password.")
        @Size(max = 128, message = "Password is too long.")
        String currentPassword,

        @NotBlank(message = "Enter a new password.")
        @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters.")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                message = "Password needs at least one letter and one number.")
        String newPassword,

        @NotBlank(message = "Please confirm your new password.")
        String confirmPassword
) {}
