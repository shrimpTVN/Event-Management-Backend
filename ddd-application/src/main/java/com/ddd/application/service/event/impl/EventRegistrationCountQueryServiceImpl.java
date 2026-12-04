package com.ddd.application.service.event.impl;

import com.ddd.application.dto.event.EventRegistrationCountDto;
import com.ddd.application.service.event.EventRegistrationCountQueryService;
import com.ddd.application.service.event.impl.EventRegistrationCountHelper.RegistrationCounts;
import com.ddd.domain.exception.BusinessException;
import com.ddd.domain.exception.ResourceNotFoundException;
import com.ddd.infrastructure.entity.EventJpaEntity;
import com.ddd.infrastructure.repository.jpaRepository.EventJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.RegistrationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventRegistrationCountQueryServiceImpl implements EventRegistrationCountQueryService {

    static final int MAX_BATCH_IDS = 100;

    private final EventJpaRepository eventJpaRepository;
    private final RegistrationJpaRepository registrationJpaRepository;
    private final Clock clock;

    @Override
    public EventRegistrationCountDto getRegistrationCount(Long eventId) {
        if (eventId == null || eventId <= 0) {
            throw BusinessException.withField("eventId", "Event id must be positive");
        }
        EventJpaEntity event = eventJpaRepository.findByIdAndIsActiveTrue(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));
        RegistrationCounts counts = EventRegistrationCountHelper.countByEventId(registrationJpaRepository, eventId);
        return toDto(event, counts, clock.instant());
    }

    @Override
    public List<EventRegistrationCountDto> getRegistrationCounts(List<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            throw BusinessException.withField("ids", "Event ids must not be empty");
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long id : eventIds) {
            if (id == null || id <= 0) {
                throw BusinessException.withField("ids", "Event ids must contain positive numbers");
            }
            uniqueIds.add(id);
        }
        if (uniqueIds.size() > MAX_BATCH_IDS) {
            throw BusinessException.withField(
                    "ids",
                    "Cannot request more than " + MAX_BATCH_IDS + " event ids at once"
            );
        }

        List<Long> distinctIds = new ArrayList<>(uniqueIds);
        Map<Long, EventJpaEntity> activeEventsById = eventJpaRepository.findAllByIdInAndIsActiveTrue(distinctIds)
                .stream()
                .collect(Collectors.toMap(EventJpaEntity::getId, Function.identity()));
        if (activeEventsById.isEmpty()) {
            return List.of();
        }

        List<Long> foundIds = distinctIds.stream()
                .filter(activeEventsById::containsKey)
                .toList();
        Map<Long, RegistrationCounts> countsById =
                EventRegistrationCountHelper.countByEventIds(registrationJpaRepository, foundIds);
        Instant now = clock.instant();

        List<EventRegistrationCountDto> results = new ArrayList<>(foundIds.size());
        for (Long id : foundIds) {
            results.add(toDto(
                    activeEventsById.get(id),
                    countsById.getOrDefault(id, RegistrationCounts.EMPTY),
                    now
            ));
        }
        return results;
    }

    private EventRegistrationCountDto toDto(EventJpaEntity event, RegistrationCounts counts, Instant now) {
        Integer capacity = event.getCapacity();
        Integer maleQuantity = event.getMaleQuantity();
        Integer femaleQuantity = event.getFemaleQuantity();
        boolean genderConstraint = event.isGenderConstraint();

        boolean isFull = capacity != null && counts.total() >= capacity;
        boolean isMaleFull = genderConstraint && maleQuantity != null && counts.male() >= maleQuantity;
        boolean isFemaleFull = genderConstraint && femaleQuantity != null && counts.female() >= femaleQuantity;
        boolean registrationClosed = event.getDateClose() != null && !now.isBefore(event.getDateClose());

        return new EventRegistrationCountDto(
                event.getId(),
                capacity,
                maleQuantity,
                femaleQuantity,
                genderConstraint,
                counts.total(),
                counts.male(),
                counts.female(),
                isFull,
                isMaleFull,
                isFemaleFull,
                registrationClosed
        );
    }
}
