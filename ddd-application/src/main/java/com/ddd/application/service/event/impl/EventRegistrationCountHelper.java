package com.ddd.application.service.event.impl;

import com.ddd.infrastructure.repository.jpaRepository.RegistrationJpaRepository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class EventRegistrationCountHelper {

    record RegistrationCounts(long total, long male, long female) {
        static final RegistrationCounts EMPTY = new RegistrationCounts(0L, 0L, 0L);

        RegistrationCounts add(String gender, long count) {
            long nextTotal = total + count;
            long nextMale = male + ("MALE".equals(gender) ? count : 0L);
            long nextFemale = female + ("FEMALE".equals(gender) ? count : 0L);
            return new RegistrationCounts(nextTotal, nextMale, nextFemale);
        }
    }

    private EventRegistrationCountHelper() {
    }

    static RegistrationCounts countByEventId(RegistrationJpaRepository registrations, Long eventId) {
        if (eventId == null) {
            return RegistrationCounts.EMPTY;
        }
        return countByEventIds(registrations, List.of(eventId))
                .getOrDefault(eventId, RegistrationCounts.EMPTY);
    }

    static Map<Long, RegistrationCounts> countByEventIds(
            RegistrationJpaRepository registrations,
            Collection<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = registrations.countActiveRegistrationsByEventIdsGroupedByGender(eventIds);
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<Long, RegistrationCounts> aggregated = new HashMap<>();
        for (Object[] row : rows) {
            if (row == null || row.length < 3 || row[0] == null || row[2] == null) {
                continue;
            }
            Long eventId = ((Number) row[0]).longValue();
            String gender = row[1] == null ? null : row[1].toString().trim().toUpperCase(Locale.ROOT);
            long count = ((Number) row[2]).longValue();
            aggregated.merge(
                    eventId,
                    RegistrationCounts.EMPTY.add(gender, count),
                    (existing, delta) -> new RegistrationCounts(
                            existing.total() + delta.total(),
                            existing.male() + delta.male(),
                            existing.female() + delta.female()
                    )
            );
        }
        return aggregated;
    }
}
