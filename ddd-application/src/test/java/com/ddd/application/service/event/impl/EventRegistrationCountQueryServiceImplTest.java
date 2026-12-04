package com.ddd.application.service.event.impl;

import com.ddd.application.dto.event.EventRegistrationCountDto;
import com.ddd.domain.exception.BusinessException;
import com.ddd.domain.exception.ResourceNotFoundException;
import com.ddd.infrastructure.entity.EventJpaEntity;
import com.ddd.infrastructure.repository.jpaRepository.EventJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.RegistrationJpaRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventRegistrationCountQueryServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-12-04T05:00:00Z");
    private final EventJpaRepository events = mock(EventJpaRepository.class);
    private final RegistrationJpaRepository registrations = mock(RegistrationJpaRepository.class);
    private final EventRegistrationCountQueryServiceImpl service =
            new EventRegistrationCountQueryServiceImpl(events, registrations, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void getRegistrationCount_returnsCountsAndIndependentQuotaFlags() {
        EventJpaEntity event = activeEvent(10L, 100, 40, 60, true, NOW.plusSeconds(600));
        when(events.findByIdAndIsActiveTrue(10L)).thenReturn(Optional.of(event));
        when(registrations.countActiveRegistrationsByEventIdsGroupedByGender(List.of(10L)))
                .thenReturn(List.of(
                        new Object[]{10L, "MALE", 40L},
                        new Object[]{10L, "FEMALE", 15L},
                        new Object[]{10L, "OTHER", 5L}
                ));

        EventRegistrationCountDto dto = service.getRegistrationCount(10L);

        assertEquals(10L, dto.eventId());
        assertEquals(100, dto.capacity());
        assertEquals(40, dto.maleQuantity());
        assertEquals(60, dto.femaleQuantity());
        assertTrue(dto.genderConstraint());
        assertEquals(60L, dto.registeredCount());
        assertEquals(40L, dto.maleRegisteredCount());
        assertEquals(15L, dto.femaleRegisteredCount());
        assertFalse(dto.isFull());
        assertTrue(dto.isMaleFull());
        assertFalse(dto.isFemaleFull());
        assertFalse(dto.registrationClosed());
    }

    @Test
    void getRegistrationCount_whenGenderConstraintDisabled_keepsGenderFullFlagsFalse() {
        EventJpaEntity event = activeEvent(11L, 10, 5, 5, false, NOW);
        when(events.findByIdAndIsActiveTrue(11L)).thenReturn(Optional.of(event));
        when(registrations.countActiveRegistrationsByEventIdsGroupedByGender(List.of(11L)))
                .thenReturn(List.<Object[]>of(new Object[]{11L, "MALE", 10L}));

        EventRegistrationCountDto dto = service.getRegistrationCount(11L);

        assertTrue(dto.isFull());
        assertFalse(dto.isMaleFull());
        assertFalse(dto.isFemaleFull());
        assertTrue(dto.registrationClosed());
    }

    @Test
    void getRegistrationCount_whenEventMissing_throwsResourceNotFound() {
        when(events.findByIdAndIsActiveTrue(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.getRegistrationCount(999L));
        verifyNoInteractions(registrations);
    }

    @Test
    void getRegistrationCounts_deduplicatesPreservesOrderAndSkipsMissingEvents() {
        EventJpaEntity first = activeEvent(10L, 50, 25, 25, true, NOW.plusSeconds(60));
        EventJpaEntity third = activeEvent(30L, 20, 0, 0, false, NOW.plusSeconds(60));
        when(events.findAllByIdInAndIsActiveTrue(List.of(30L, 20L, 10L)))
                .thenReturn(List.of(first, third));
        when(registrations.countActiveRegistrationsByEventIdsGroupedByGender(List.of(30L, 10L)))
                .thenReturn(List.of(
                        new Object[]{10L, "FEMALE", 25L},
                        new Object[]{30L, "MALE", 2L}
                ));

        List<EventRegistrationCountDto> result = service.getRegistrationCounts(List.of(30L, 20L, 10L, 30L));

        assertEquals(2, result.size());
        assertEquals(30L, result.get(0).eventId());
        assertEquals(2L, result.get(0).registeredCount());
        assertEquals(10L, result.get(1).eventId());
        assertEquals(25L, result.get(1).femaleRegisteredCount());
        assertTrue(result.get(1).isFemaleFull());
        assertFalse(result.get(1).isMaleFull());
    }

    @Test
    void getRegistrationCounts_rejectsEmptyNullNegativeOrOversizedBatches() {
        assertThrows(BusinessException.class, () -> service.getRegistrationCounts(null));
        assertThrows(BusinessException.class, () -> service.getRegistrationCounts(List.of()));
        assertThrows(BusinessException.class, () -> service.getRegistrationCounts(List.of(0L, 1L)));

        List<Long> oversized = new ArrayList<>();
        for (long i = 1; i <= 101; i++) {
            oversized.add(i);
        }
        assertThrows(BusinessException.class, () -> service.getRegistrationCounts(oversized));
        verifyNoInteractions(events, registrations);
    }

    private EventJpaEntity activeEvent(
            Long id,
            int capacity,
            int maleQuantity,
            int femaleQuantity,
            boolean genderConstraint,
            Instant dateClose
    ) {
        EventJpaEntity entity = new EventJpaEntity();
        entity.setId(id);
        entity.setCapacity(capacity);
        entity.setMaleQuantity(maleQuantity);
        entity.setFemaleQuantity(femaleQuantity);
        entity.setGenderConstraint(genderConstraint);
        entity.setDateClose(dateClose);
        entity.setIsActive(true);
        return entity;
    }
}
