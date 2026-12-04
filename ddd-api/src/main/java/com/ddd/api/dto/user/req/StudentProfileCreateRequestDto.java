package com.ddd.api.dto.user.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record StudentProfileCreateRequestDto(
        @NotBlank(message = "First name is required")
        @Size(max = 100, message = "First name cannot exceed 100 characters")
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 100, message = "Last name cannot exceed 100 characters")
        String lastName,

        @NotBlank(message = "Gender is required")
        @Pattern(regexp = "^(MALE|FEMALE|OTHER)$", message = "Gender must be MALE, FEMALE, or OTHER")
        String gender,

        @NotBlank(message = "Student ID is required")
        @Size(max = 50, message = "Student ID cannot exceed 50 characters")
        String studentId,

        @NotNull(message = "Cohort kNumber is required")
        @Positive(message = "Cohort kNumber must be positive")
        @Max(value = 100, message = "Cohort kNumber cannot exceed 100")
        Integer kNumber,

        @NotNull(message = "Major ID is required")
        @Positive(message = "Major ID must be positive")
        Integer majorId,

        @Positive(message = "School ID must be positive")
        Integer schoolId,

        @Size(max = 2048, message = "Avatar URL cannot exceed 2048 characters")
        String avatarUrl
) {
}
