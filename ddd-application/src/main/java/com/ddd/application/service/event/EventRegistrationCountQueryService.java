package com.ddd.application.service.event;

import com.ddd.application.dto.event.EventRegistrationCountDto;

import java.util.List;

public interface EventRegistrationCountQueryService {
    EventRegistrationCountDto getRegistrationCount(Long eventId);

    List<EventRegistrationCountDto> getRegistrationCounts(List<Long> eventIds);
}
