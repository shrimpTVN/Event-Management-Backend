package com.ddd.application.dto.event;

public record EventRegistrationCountDto(
        Long eventId,
        Integer capacity,
        Integer maleQuantity,
        Integer femaleQuantity,
        boolean genderConstraint,
        long registeredCount,
        long maleRegisteredCount,
        long femaleRegisteredCount,
        boolean isFull,
        boolean isMaleFull,
        boolean isFemaleFull,
        boolean registrationClosed
) {
}
