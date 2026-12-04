package com.ddd.api.dto.event.res;

import com.fasterxml.jackson.annotation.JsonProperty;

public record EventRegistrationCountResponseDto(
        Long eventId,
        Integer capacity,
        Integer maleQuantity,
        Integer femaleQuantity,
        boolean genderConstraint,
        long registeredCount,
        long maleRegisteredCount,
        long femaleRegisteredCount,
        @JsonProperty("isFull") boolean isFull,
        @JsonProperty("isMaleFull") boolean isMaleFull,
        @JsonProperty("isFemaleFull") boolean isFemaleFull,
        boolean registrationClosed
) {
}
