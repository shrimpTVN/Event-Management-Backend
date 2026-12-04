# Event Registration Counts (Backend Only) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Expose active registration counts including gender breakdown (`maleRegisteredCount`, `femaleRegisteredCount`) both on existing event responses and via lightweight single/batch on-demand `registration-counts` endpoints in `ddd/` (no WebSockets/polling/SSE, no FE changes).

**Architecture:** Add one grouped JPQL query on `RegistrationJpaRepository` (`(eventId, UPPER(gender))`) plus lightweight active-event queries on `EventJpaRepository`, centralize row aggregation in a shared `EventRegistrationCountHelper`, upgrade `EventResponseEnricher` + `EventInfoDto`/`EventResponseDto`, and expose `GET /api/events/{id}/registration-counts` and `GET /api/events/registration-counts?ids=...` through `EventRegistrationCountQueryService` and `EventController`.

**Tech Stack:** Java 21, Spring Boot 4, Spring Data JPA, MapStruct, Lombok, JUnit 5, Mockito, MockMvc.

**Design Spec:** [2026-12-04-event-registration-counts-be-design.md](../specs/2026-12-04-event-registration-counts-be-design.md)

---

## File Structure

### Created Files
- `ddd-application/src/main/java/com/ddd/application/dto/event/EventRegistrationCountDto.java` — Application DTO holding capacity, gender limits, active total/male/female counts, and derived status flags.
- `ddd-application/src/main/java/com/ddd/application/service/event/EventRegistrationCountQueryService.java` — Query service interface for single and batch event registration counts.
- `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountHelper.java` — Package-private helper converting grouped JPQL `Object[]` rows into `RegistrationCounts(total, male, female)`.
- `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImpl.java` — Implementation validating batch IDs, loading active events, and computing quota flags via `Clock`.
- `ddd-api/src/main/java/com/ddd/api/dto/event/res/EventRegistrationCountResponseDto.java` — Public API response record wrapped in `BaseResponse<T>`.
- `ddd-application/src/test/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImplTest.java` — Unit tests for `EventRegistrationCountQueryServiceImpl`.
- `ddd-api/src/test/java/com/ddd/api/controller/EventControllerTest.java` — Standalone MockMvc tests for `EventController` registration count endpoints and event detail gender counts.

### Modified Files
- `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/RegistrationJpaRepository.java` — Add `countActiveRegistrationsByEventIdsGroupedByGender`.
- `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/EventJpaRepository.java` — Add lightweight `findByIdAndIsActiveTrue` and `findAllByIdInAndIsActiveTrue`.
- `ddd-application/src/main/java/com/ddd/application/dto/event/EventInfoDto.java` — Add `maleRegisteredCount` and `femaleRegisteredCount`, backward-compatible constructors, and updated `withRegistrationInfo`.
- `ddd-application/src/main/java/com/ddd/application/mapper/EventDtoMapper.java` — Default `maleRegisteredCount` and `femaleRegisteredCount` to `0L` in `toInfoDto`.
- `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventResponseEnricher.java` — Use `EventRegistrationCountHelper` to enrich total, male, and female counts in 1 query.
- `ddd-api/src/main/java/com/ddd/api/dto/event/res/EventResponseDto.java` — Add `maleRegisteredCount` and `femaleRegisteredCount` and update delegating constructors.
- `ddd-api/src/main/java/com/ddd/api/mapper/EventApiMapper.java` — Add `toRegistrationCountResponseDto`.
- `ddd-api/src/main/java/com/ddd/api/controller/EventController.java` — Add `GET /{id:[0-9]+}/registration-counts` and `GET /registration-counts`.
- `ddd-application/src/test/java/com/ddd/application/service/event/impl/EventResponseEnricherTest.java` — Update and extend enrichment tests for gender counts.
- `ddd-api/src/test/java/com/ddd/api/mapper/EventApiMapperTest.java` — Add assertions for `maleRegisteredCount`, `femaleRegisteredCount`, and `EventRegistrationCountResponseDto`.

> **Pre-existing repo note:** Verify `ddd-application` tests carefully if `UserCommandServiceImplTest.java` still has an unrelated pre-existing constructor compile error on the branch; run targeted `mvn` test-compile/surefire checks as documented in each task, and verify `ddd-infrastructure` + `ddd-api` cleanly.

---

### Task 1: Repository Queries for Grouped Gender Counts & Lightweight Event Lookups

**Files:**
- Modify: `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/RegistrationJpaRepository.java:22-37`
- Modify: `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/EventJpaRepository.java:29-45`

- [ ] **Step 1: Add `countActiveRegistrationsByEventIdsGroupedByGender` to `RegistrationJpaRepository`**

Edit `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/RegistrationJpaRepository.java` right after `countActiveRegistrationsByEventIdAndGender` (line 36):

```java
    @Query("SELECT r.id.eventId, UPPER(u.gender), COUNT(r) FROM RegistrationJpaEntity r " +
            "LEFT JOIN r.user u " +
            "WHERE r.id.eventId IN :eventIds " +
            "AND r.status <> com.ddd.domain.enums.RegistrationStatusEnum.CANCELLED " +
            "GROUP BY r.id.eventId, UPPER(u.gender)")
    List<Object[]> countActiveRegistrationsByEventIdsGroupedByGender(@Param("eventIds") Collection<Long> eventIds);
```

- [ ] **Step 2: Add lightweight active event lookup methods to `EventJpaRepository`**

Edit `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/EventJpaRepository.java` after `findByIdInAndIsActiveTrue` (line 42) so quota count queries do not eagerly load `@EntityGraph` associations:

```java
    Optional<EventJpaEntity> findByIdAndIsActiveTrue(Long id);

    List<EventJpaEntity> findAllByIdInAndIsActiveTrue(Collection<Long> ids);
```

Make sure `java.util.Collection` is imported cleanly in `EventJpaRepository.java` (or use `java.util.Collection<Long>`).

- [ ] **Step 3: Compile `ddd-infrastructure` to verify repository syntax & Spring Data JPA module**

Run:
```bash
mvn -pl ddd-infrastructure -am test-compile
```
Expected: `BUILD SUCCESS` for `ddd-domain` and `ddd-infrastructure`.

- [ ] **Step 4: Commit repository changes**

```bash
git -C /home/shrimp/code/EventManagement/ddd add \
  ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/RegistrationJpaRepository.java \
  ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/EventJpaRepository.java
git -C /home/shrimp/code/EventManagement/ddd commit -m "feat(event): add grouped gender registration count and lightweight event queries"
```

---

### Task 2: Extend `EventInfoDto`, `EventDtoMapper`, Shared Aggregation Helper, and `EventResponseEnricher`

**Files:**
- Modify: `ddd-application/src/main/java/com/ddd/application/dto/event/EventInfoDto.java:8-67`
- Modify: `ddd-application/src/main/java/com/ddd/application/mapper/EventDtoMapper.java:47-62`
- Create: `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountHelper.java`
- Modify: `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventResponseEnricher.java:1-52`
- Modify: `ddd-application/src/test/java/com/ddd/application/service/event/impl/EventResponseEnricherTest.java:1-88`

- [ ] **Step 1: Update `EventResponseEnricherTest` first (TDD)**

Replace `ddd-application/src/test/java/com/ddd/application/service/event/impl/EventResponseEnricherTest.java` so it expects `countActiveRegistrationsByEventIdsGroupedByGender` and asserts `registeredCount`, `maleRegisteredCount`, and `femaleRegisteredCount` (including `OTHER` / null gender counted into `registeredCount` only):

```java
package com.ddd.application.service.event.impl;

import com.ddd.application.dto.event.EventInfoDto;
import com.ddd.domain.enums.FollowingStatusEnum;
import com.ddd.infrastructure.repository.jpaRepository.FollowingJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.RegistrationJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventResponseEnricherTest {
    private static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");
    private final RegistrationJpaRepository registrations = mock(RegistrationJpaRepository.class);
    private final FollowingJpaRepository following = mock(FollowingJpaRepository.class);
    private final EventResponseEnricher enricher =
            new EventResponseEnricher(registrations, following, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void enrichesSignedInPageWithOneQueryPerDataSourceAndPreservesPaging() {
        var pageable = PageRequest.of(1, 2);
        var events = new PageImpl<>(List.of(event(42L, 14L, NOW), event(57L, null, NOW.plusSeconds(1))), pageable, 9);
        when(registrations.countActiveRegistrationsByEventIdsGroupedByGender(List.of(42L, 57L)))
                .thenReturn(List.of(
                        new Object[]{42L, "MALE", 5L},
                        new Object[]{42L, "FEMALE", 6L},
                        new Object[]{42L, "OTHER", 1L}
                ));
        when(following.findFollowedFanpageIdsByUserId(9L, FollowingStatusEnum.FOLLOWING))
                .thenReturn(Set.of(14L));

        var result = enricher.enrich(events, 9L);

        assertEquals(pageable, result.getPageable());
        assertEquals(9, result.getTotalElements());
        var first = result.getContent().get(0);
        assertEquals(12L, first.registeredCount());
        assertEquals(5L, first.maleRegisteredCount());
        assertEquals(6L, first.femaleRegisteredCount());
        assertTrue(first.isFollowFanpage());
        assertTrue(first.isFull());
        assertTrue(first.registrationClosed());

        var second = result.getContent().get(1);
        assertEquals(57L, second.id());
        assertEquals(0L, second.registeredCount());
        assertEquals(0L, second.maleRegisteredCount());
        assertEquals(0L, second.femaleRegisteredCount());
        assertFalse(second.isFollowFanpage());
        assertFalse(second.isFull());
        assertFalse(second.registrationClosed());

        verify(registrations).countActiveRegistrationsByEventIdsGroupedByGender(List.of(42L, 57L));
        verify(following).findFollowedFanpageIdsByUserId(9L, FollowingStatusEnum.FOLLOWING);
        verifyNoMoreInteractions(registrations, following);
    }

    @Test
    void enrichesAnonymousDetailWithoutLookingUpFollows() {
        when(registrations.countActiveRegistrationsByEventIdsGroupedByGender(List.of(42L)))
                .thenReturn(List.of(
                        new Object[]{42L, "MALE", 4L},
                        new Object[]{42L, "FEMALE", 5L},
                        new Object[]{42L, null, 2L}
                ));

        var result = enricher.enrich(event(42L, 14L, NOW.minusSeconds(1)), null);

        assertEquals(11L, result.registeredCount());
        assertEquals(4L, result.maleRegisteredCount());
        assertEquals(5L, result.femaleRegisteredCount());
        assertFalse(result.isFollowFanpage());
        assertFalse(result.isFull());
        assertTrue(result.registrationClosed());
        verifyNoInteractions(following);
    }

    @Test
    void enrichesSignedInDetailWithFollowFanpageFlag() {
        when(registrations.countActiveRegistrationsByEventIdsGroupedByGender(List.of(42L)))
                .thenReturn(List.<Object[]>of(new Object[]{42L, "FEMALE", 3L}));
        when(following.findFollowedFanpageIdsByUserId(9L, FollowingStatusEnum.FOLLOWING))
                .thenReturn(Set.of(14L));

        var result = enricher.enrich(event(42L, 14L, NOW.plusSeconds(600)), 9L);

        assertEquals(3L, result.registeredCount());
        assertEquals(0L, result.maleRegisteredCount());
        assertEquals(3L, result.femaleRegisteredCount());
        assertTrue(result.isFollowFanpage());
        assertFalse(result.isFull());
        assertFalse(result.registrationClosed());
    }

    private EventInfoDto event(long id, Long fanpageId, Instant close) {
        return new EventInfoDto(id, "Volunteering", "Help out", "Campus hall",
                NOW.minusSeconds(3600), close, NOW.plusSeconds(3600), 12, 6, 6,
                "banner.png", "PUBLISHED", 10L, "Volunteer", 11L, "Service",
                "Campus volunteers", fanpageId, true, true, null, NOW, List.of());
    }
}
```

- [ ] **Step 2: Run `EventResponseEnricherTest` to confirm it fails before implementation**

Run:
```bash
mvn -pl ddd-application -Dtest=EventResponseEnricherTest test
```
Expected: FAIL (compilation error: `maleRegisteredCount()` missing on `EventInfoDto`).

- [ ] **Step 3: Create `EventRegistrationCountHelper.java`**

Create `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountHelper.java`:

```java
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
```

- [ ] **Step 4: Add `maleRegisteredCount` and `femaleRegisteredCount` to `EventInfoDto` and update `EventDtoMapper`**

In `ddd-application/src/main/java/com/ddd/application/dto/event/EventInfoDto.java`:
1. Append `Long maleRegisteredCount, Long femaleRegisteredCount` to the canonical record header (lines 40-42):

```java
        String fanpageAvatarUrl,
        String orgName,
        Long maleRegisteredCount,
        Long femaleRegisteredCount
) {
```

2. Update the 30-arg delegating constructor (lines 43-57) to pass `0L, 0L`:

```java
        this(id, name, description, location, dateOpen, dateClose, dateHappen, capacity, maleQuantity,
                femaleQuantity, bannerUrl, status, eventTypeId, eventTypeName, criteriaId, criteriaName,
                fanpageName, fanpageId, schoolId, schoolName, isActive, allowSelfCheck, semester, updatedAt,
                eventPoints, registeredCount, isFollowFanpage, isFull, registrationClosed, genderConstraint,
                null, null, null, 0L, 0L);
```

3. Replace/overload `withRegistrationInfo` (lines 59-67) keeping backward compatibility for existing 4-arg callers:

```java
    public EventInfoDto withRegistrationInfo(long count, boolean followsFanpage, boolean full, boolean closed) {
        return withRegistrationInfo(
                count,
                maleRegisteredCount != null ? maleRegisteredCount : 0L,
                femaleRegisteredCount != null ? femaleRegisteredCount : 0L,
                followsFanpage,
                full,
                closed
        );
    }

    public EventInfoDto withRegistrationInfo(
            long count,
            long maleCount,
            long femaleCount,
            boolean followsFanpage,
            boolean full,
            boolean closed
    ) {
        return new EventInfoDto(
                id, name, description, location, dateOpen, dateClose, dateHappen,
                capacity, maleQuantity, femaleQuantity, bannerUrl, status,
                eventTypeId, eventTypeName, criteriaId, criteriaName, fanpageName,
                fanpageId, schoolId, schoolName, isActive, allowSelfCheck, semester, updatedAt, eventPoints,
                count, followsFanpage, full, closed, genderConstraint, violationReason, fanpageAvatarUrl, orgName,
                maleCount, femaleCount
        );
    }
```

In `ddd-application/src/main/java/com/ddd/application/mapper/EventDtoMapper.java`, add default mappings on `toInfoDto(EventJpaEntity)` (lines 59-61):

```java
    @Mapping(target = "maleRegisteredCount", constant = "0L")
    @Mapping(target = "femaleRegisteredCount", constant = "0L")
    EventInfoDto toInfoDto(EventJpaEntity entity);
```

- [ ] **Step 5: Update `EventResponseEnricher.java` to populate gender counts**

Update `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventResponseEnricher.java`:

```java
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
```

- [ ] **Step 6: Run `EventResponseEnricherTest`, `EventDtoMapperTest`, and `StoredEventQueryServiceImplTest`**

Run:
```bash
mvn -pl ddd-infrastructure,ddd-application -Dtest=EventResponseEnricherTest,EventDtoMapperTest,StoredEventQueryServiceImplTest test
```
Expected: All tests in those 3 test classes PASS. (If `test-compile` in `ddd-application` hits the pre-existing `UserCommandServiceImplTest` compile issue unrelated to event code, verify compilation of `ddd-application` main sources with `mvn -pl ddd-application -am compile` and run those test classes directly with `javac` + `surefire:test` if needed.)

- [ ] **Step 7: Commit `EventInfoDto` + `EventResponseEnricher` changes**

```bash
git -C /home/shrimp/code/EventManagement/ddd add \
  ddd-application/src/main/java/com/ddd/application/dto/event/EventInfoDto.java \
  ddd-application/src/main/java/com/ddd/application/mapper/EventDtoMapper.java \
  ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountHelper.java \
  ddd-application/src/main/java/com/ddd/application/service/event/impl/EventResponseEnricher.java \
  ddd-application/src/test/java/com/ddd/application/service/event/impl/EventResponseEnricherTest.java
git -C /home/shrimp/code/EventManagement/ddd commit -m "feat(event): enrich EventInfoDto with male and female registration counts"
```

---

### Task 3: `EventRegistrationCountDto` & `EventRegistrationCountQueryService`

**Files:**
- Create: `ddd-application/src/main/java/com/ddd/application/dto/event/EventRegistrationCountDto.java`
- Create: `ddd-application/src/main/java/com/ddd/application/service/event/EventRegistrationCountQueryService.java`
- Create: `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImpl.java`
- Create: `ddd-application/src/test/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImplTest.java`

- [ ] **Step 1: Create `EventRegistrationCountDto` and `EventRegistrationCountQueryService` interface**

Create `ddd-application/src/main/java/com/ddd/application/dto/event/EventRegistrationCountDto.java`:

```java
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
```

Create `ddd-application/src/main/java/com/ddd/application/service/event/EventRegistrationCountQueryService.java`:

```java
package com.ddd.application.service.event;

import com.ddd.application.dto.event.EventRegistrationCountDto;

import java.util.List;

public interface EventRegistrationCountQueryService {
    EventRegistrationCountDto getRegistrationCount(Long eventId);

    List<EventRegistrationCountDto> getRegistrationCounts(List<Long> eventIds);
}
```

- [ ] **Step 2: Write unit tests in `EventRegistrationCountQueryServiceImplTest` (TDD)**

Create `ddd-application/src/test/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImplTest.java`:

```java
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
```

- [ ] **Step 3: Implement `EventRegistrationCountQueryServiceImpl`**

Create `ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImpl.java`:

```java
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
```

- [ ] **Step 4: Run `EventRegistrationCountQueryServiceImplTest`**

Run:
```bash
mvn -pl ddd-application -Dtest=EventRegistrationCountQueryServiceImplTest test
```
Expected: All 5 tests PASS.

- [ ] **Step 5: Commit `EventRegistrationCountQueryService` + DTOs + tests**

```bash
git -C /home/shrimp/code/EventManagement/ddd add \
  ddd-application/src/main/java/com/ddd/application/dto/event/EventRegistrationCountDto.java \
  ddd-application/src/main/java/com/ddd/application/service/event/EventRegistrationCountQueryService.java \
  ddd-application/src/main/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImpl.java \
  ddd-application/src/test/java/com/ddd/application/service/event/impl/EventRegistrationCountQueryServiceImplTest.java
git -C /home/shrimp/code/EventManagement/ddd commit -m "feat(event): add EventRegistrationCountQueryService for single and batch quota queries"
```

---

### Task 4: API DTOs, Mapper, and `EventController` Endpoints

**Files:**
- Modify: `ddd-api/src/main/java/com/ddd/api/dto/event/res/EventResponseDto.java:9-214`
- Create: `ddd-api/src/main/java/com/ddd/api/dto/event/res/EventRegistrationCountResponseDto.java`
- Modify: `ddd-api/src/main/java/com/ddd/api/mapper/EventApiMapper.java:30-44`
- Modify: `ddd-api/src/main/java/com/ddd/api/controller/EventController.java:10-90`
- Modify: `ddd-api/src/test/java/com/ddd/api/mapper/EventApiMapperTest.java:48-74`
- Create: `ddd-api/src/test/java/com/ddd/api/controller/EventControllerTest.java`

- [ ] **Step 1: Update `EventApiMapperTest` and create `EventControllerTest` (TDD)**

In `ddd-api/src/test/java/com/ddd/api/mapper/EventApiMapperTest.java`:
- Import `com.ddd.application.dto.event.EventRegistrationCountDto;`
- In `sharedEventMapperUsesRegistrationDataWithoutRecommendationContext()`, also assert:
  - `mapper.toResponseDto(event().withRegistrationInfo(12, 7, 5, false, true, true))` maps `registeredCount == 12L`, `maleRegisteredCount == 7L`, `femaleRegisteredCount == 5L`.
- Add `@Test void mapsEventRegistrationCountDtoWithBooleanJsonNames()` verifying `mapper.toRegistrationCountResponseDto(...)` serializes JSON keys `"isFull"`, `"isMaleFull"`, `"isFemaleFull"`, `"registrationClosed"`, `"registeredCount"`, `"maleRegisteredCount"`, `"femaleRegisteredCount"`:

```java
    @Test
    void mapsEventRegistrationCountDtoWithExpectedJsonKeys() {
        var dto = new EventRegistrationCountDto(
                42L, 100, 40, 60, true, 55L, 40L, 15L, false, true, false, false
        );

        var response = mapper.toRegistrationCountResponseDto(dto);
        var json = new ObjectMapper().findAndRegisterModules().valueToTree(response);

        assertEquals(42L, json.path("eventId").asLong());
        assertEquals(55L, json.path("registeredCount").asLong());
        assertEquals(40L, json.path("maleRegisteredCount").asLong());
        assertEquals(15L, json.path("femaleRegisteredCount").asLong());
        assertFalse(json.path("isFull").asBoolean());
        assertTrue(json.path("isMaleFull").asBoolean());
        assertFalse(json.path("isFemaleFull").asBoolean());
        assertFalse(json.path("registrationClosed").asBoolean());
        assertFalse(json.has("full"));
        assertFalse(json.has("maleFull"));
        assertFalse(json.has("femaleFull"));
    }
```

Create `ddd-api/src/test/java/com/ddd/api/controller/EventControllerTest.java`:

```java
package com.ddd.api.controller;

import com.ddd.api.dto.event.res.EventRegistrationCountResponseDto;
import com.ddd.api.dto.event.res.EventResponseDto;
import com.ddd.api.exception.GlobalExceptionHandler;
import com.ddd.api.mapper.EventApiMapper;
import com.ddd.application.dto.event.EventInfoDto;
import com.ddd.application.dto.event.EventRegistrationCountDto;
import com.ddd.application.service.event.DailyEventRecommendationService;
import com.ddd.application.service.event.EventCommandService;
import com.ddd.application.service.event.EventQueryService;
import com.ddd.application.service.event.EventRegistrationCountQueryService;
import com.ddd.application.service.event.EventViewCommandService;
import com.ddd.application.service.event.StoredEventCommandService;
import com.ddd.application.service.event.StoredEventQueryService;
import com.ddd.domain.exception.BusinessException;
import com.ddd.domain.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class EventControllerTest {

    @Mock
    private EventCommandService eventCommandService;
    @Mock
    private EventQueryService eventQueryService;
    @Mock
    private StoredEventCommandService storedEventCommandService;
    @Mock
    private StoredEventQueryService storedEventQueryService;
    @Mock
    private DailyEventRecommendationService eventRecommendationService;
    @Mock
    private EventApiMapper eventApiMapper;
    @Mock
    private EventViewCommandService eventViewCommandService;
    @Mock
    private EventRegistrationCountQueryService eventRegistrationCountQueryService;

    @InjectMocks
    private EventController eventController;

    private MockMvc mockMvc() {
        return MockMvcBuilders.standaloneSetup(eventController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getEventRegistrationCounts_returnsSingleEventQuotaSnapshot() throws Exception {
        var dto = new EventRegistrationCountDto(
                42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false
        );
        var responseDto = new EventRegistrationCountResponseDto(
                42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false
        );
        when(eventRegistrationCountQueryService.getRegistrationCount(42L)).thenReturn(dto);
        when(eventApiMapper.toRegistrationCountResponseDto(dto)).thenReturn(responseDto);

        mockMvc().perform(get("/events/42/registration-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.eventId").value(42))
                .andExpect(jsonPath("$.data.registeredCount").value(85))
                .andExpect(jsonPath("$.data.maleRegisteredCount").value(50))
                .andExpect(jsonPath("$.data.femaleRegisteredCount").value(35))
                .andExpect(jsonPath("$.data.isFull").value(false))
                .andExpect(jsonPath("$.data.isMaleFull").value(true))
                .andExpect(jsonPath("$.data.isFemaleFull").value(false))
                .andExpect(jsonPath("$.data.registrationClosed").value(false));
    }

    @Test
    void getEventRegistrationCounts_whenMissingEvent_returns404() throws Exception {
        when(eventRegistrationCountQueryService.getRegistrationCount(999L))
                .thenThrow(new ResourceNotFoundException("Event not found with id: 999"));

        mockMvc().perform(get("/events/999/registration-counts"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getEventsRegistrationCounts_returnsBatchListAndHandlesValidationErrors() throws Exception {
        var dto1 = new EventRegistrationCountDto(42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false);
        var dto2 = new EventRegistrationCountDto(43L, 20, 0, 0, false, 20L, 12L, 8L, true, false, false, false);
        var res1 = new EventRegistrationCountResponseDto(42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false);
        var res2 = new EventRegistrationCountResponseDto(43L, 20, 0, 0, false, 20L, 12L, 8L, true, false, false, false);

        when(eventRegistrationCountQueryService.getRegistrationCounts(List.of(42L, 43L)))
                .thenReturn(List.of(dto1, dto2));
        when(eventApiMapper.toRegistrationCountResponseDto(dto1)).thenReturn(res1);
        when(eventApiMapper.toRegistrationCountResponseDto(dto2)).thenReturn(res2);

        mockMvc().perform(get("/events/registration-counts").param("ids", "42,43"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].eventId").value(42))
                .andExpect(jsonPath("$.data[1].isFull").value(true));

        verify(eventRegistrationCountQueryService).getRegistrationCounts(List.of(42L, 43L));
    }

    @Test
    void getEventsRegistrationCounts_whenInvalidIds_returns400() throws Exception {
        when(eventRegistrationCountQueryService.getRegistrationCounts(null))
                .thenThrow(BusinessException.withField("ids", "Event ids must not be empty"));

        mockMvc().perform(get("/events/registration-counts"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.ids").value("Event ids must not be empty"));
    }

    @Test
    void getEventById_exposesGenderCounts() throws Exception {
        Instant now = Instant.parse("2026-12-04T05:00:00Z");
        var info = new EventInfoDto(
                42L, "Event", "Desc", "Hall", now, now.plusSeconds(3600), now.plusSeconds(7200),
                100, 50, 50, "banner.png", "PUBLISHED", 1L, "Type", 2L, "Criteria",
                "Club", 3L, null, null, true, true, null, now, List.of(),
                15L, false, false, false, true, null, null, null, 9L, 6L
        );
        var res = new EventResponseDto(
                42L, "Event", "Desc", "Hall", now, now.plusSeconds(3600), now.plusSeconds(7200),
                100, 50, 50, "banner.png", "PUBLISHED", 1L, "Type", 2L, "Criteria",
                "Club", 3L, null, null, true, true, null, List.of(), now,
                15L, false, false, false, true, null, null, null, 9L, 6L
        );
        when(eventQueryService.getEventById(42L)).thenReturn(info);
        when(eventApiMapper.toResponseDto(info)).thenReturn(res);

        mockMvc().perform(get("/events/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registeredCount").value(15))
                .andExpect(jsonPath("$.data.maleRegisteredCount").value(9))
                .andExpect(jsonPath("$.data.femaleRegisteredCount").value(6));
    }
}
```

- [ ] **Step 2: Run tests to verify they fail before API implementation**

Run:
```bash
mvn -pl ddd-api -Dtest=EventApiMapperTest,EventControllerTest test
```
Expected: FAIL (compilation error: `EventRegistrationCountResponseDto` not found).

- [ ] **Step 3: Create `EventRegistrationCountResponseDto`, extend `EventResponseDto`, and update `EventApiMapper`**

Create `ddd-api/src/main/java/com/ddd/api/dto/event/res/EventRegistrationCountResponseDto.java`:

```java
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
```

Update `ddd-api/src/main/java/com/ddd/api/dto/event/res/EventResponseDto.java`:
1. Append `Long maleRegisteredCount, Long femaleRegisteredCount` to the canonical record header (after `String orgName`).
2. Append `, 0L, 0L` to all 6 delegating `this(...)` constructors (lines 73, 103, 131, 158, 184, 212).

Update `ddd-api/src/main/java/com/ddd/api/mapper/EventApiMapper.java` to add:

```java
    EventRegistrationCountResponseDto toRegistrationCountResponseDto(EventRegistrationCountDto dto);
```

(with `import com.ddd.api.dto.event.res.EventRegistrationCountResponseDto;`).

- [ ] **Step 4: Wire endpoints into `EventController`**

In `ddd-api/src/main/java/com/ddd/api/controller/EventController.java`:
1. Inject `private final EventRegistrationCountQueryService eventRegistrationCountQueryService;`
2. Add endpoints:

```java
    @GetMapping("/{id:[0-9]+}/registration-counts")
    public BaseResponse<EventRegistrationCountResponseDto> getEventRegistrationCounts(
            @PathVariable Long id) {
        return BaseResponse.of(eventApiMapper.toRegistrationCountResponseDto(
                eventRegistrationCountQueryService.getRegistrationCount(id)
        ));
    }

    @GetMapping("/registration-counts")
    public BaseResponse<List<EventRegistrationCountResponseDto>> getEventsRegistrationCounts(
            @RequestParam(required = false) List<Long> ids) {
        List<EventRegistrationCountResponseDto> counts = eventRegistrationCountQueryService.getRegistrationCounts(ids)
                .stream()
                .map(eventApiMapper::toRegistrationCountResponseDto)
                .toList();
        return BaseResponse.of(counts);
    }
```

- [ ] **Step 5: Run `ddd-api` verification tests**

Run:
```bash
mvn -pl ddd-api -am test-compile
mvn -pl ddd-api -Dtest=EventApiMapperTest,EventControllerTest test
```
Expected: Compile succeeds and all tests in `EventApiMapperTest` and `EventControllerTest` PASS.

- [ ] **Step 6: Run full `ddd-api` and targeted `ddd-application` verification suites**

Run:
```bash
mvn -pl ddd-api test
mvn -pl ddd-application -Dtest=EventResponseEnricherTest,EventRegistrationCountQueryServiceImplTest,EventDtoMapperTest,StoredEventQueryServiceImplTest test
```
Expected: All `ddd-api` tests PASS and all targeted `ddd-application` tests PASS.

- [ ] **Step 7: Commit API changes**

```bash
git -C /home/shrimp/code/EventManagement/ddd add \
  ddd-api/src/main/java/com/ddd/api/dto/event/res/EventResponseDto.java \
  ddd-api/src/main/java/com/ddd/api/dto/event/res/EventRegistrationCountResponseDto.java \
  ddd-api/src/main/java/com/ddd/api/mapper/EventApiMapper.java \
  ddd-api/src/main/java/com/ddd/api/controller/EventController.java \
  ddd-api/src/test/java/com/ddd/api/mapper/EventApiMapperTest.java \
  ddd-api/src/test/java/com/ddd/api/controller/EventControllerTest.java
git -C /home/shrimp/code/EventManagement/ddd commit -m "feat(event): expose single and batch registration count API endpoints"
```
