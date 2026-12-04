package com.ddd.application.service.event.impl;

import com.ddd.application.dto.event.EventInfoDto;
import com.ddd.application.service.event.impl.EventRegistrationCountHelper.RegistrationCounts;
import com.ddd.domain.enums.FollowingStatusEnum;
import com.ddd.infrastructure.repository.jpaRepository.FollowingJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.RegistrationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class EventResponseEnricher {
    private final RegistrationJpaRepository registrations;
    private final FollowingJpaRepository following;
    private final Clock clock;

    public EventInfoDto enrich(EventInfoDto event, Long userId) {
        var now = clock.instant();
        RegistrationCounts counts = EventRegistrationCountHelper.countByEventId(registrations, event.id());
        return withRegistrationInfo(event, counts, followedFanpages(userId), now);
    }

    public Page<EventInfoDto> enrich(Page<EventInfoDto> page, Long userId) {
        if (page.isEmpty()) {
            return page;
        }
        var now = clock.instant();
        var ids = page.getContent().stream().map(EventInfoDto::id).toList();
        var counts = EventRegistrationCountHelper.countByEventIds(registrations, ids);
        var followed = followedFanpages(userId);
        return page.map(event -> withRegistrationInfo(
                event,
                counts.getOrDefault(event.id(), RegistrationCounts.EMPTY),
                followed,
                now
        ));
    }

    private Set<Long> followedFanpages(Long userId) {
        return userId == null ? Set.of()
                : following.findFollowedFanpageIdsByUserId(userId, FollowingStatusEnum.FOLLOWING);
    }

    private EventInfoDto withRegistrationInfo(EventInfoDto event, RegistrationCounts counts, Set<Long> followed, Instant now) {
        boolean followsFanpage = event.fanpageId() != null && followed.contains(event.fanpageId());
        boolean full = event.capacity() != null && counts.total() >= event.capacity();
        boolean closed = event.dateClose() != null && !now.isBefore(event.dateClose());
        return event.withRegistrationInfo(counts.total(), counts.male(), counts.female(), followsFanpage, full, closed);
    }
}
