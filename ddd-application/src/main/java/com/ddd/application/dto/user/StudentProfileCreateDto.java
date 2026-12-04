package com.ddd.application.dto.user;

public record StudentProfileCreateDto(
        String firstName,
        String lastName,
        String gender,
        String studentId,
        Integer kNumber,
        Integer majorId,
        Integer schoolId,
        String avatarUrl
) {
}
