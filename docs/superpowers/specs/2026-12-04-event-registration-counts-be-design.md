# Event Registration Counts Backend Design (BE-Only)

**Date:** 2026-12-04
**Status:** Approved Design (BE Scope Only)
**Modules Affected:** `ddd-infrastructure`, `ddd-application`, `ddd-api`

---

## 1. Context & Goals

Students and fanpage members need accurate event registration counts—including gender-specific breakdowns (`maleRegisteredCount`, `femaleRegisteredCount`)—without introducing WebSockets, background polling, or Server-Sent Events (SSE).

This design addresses the **Backend (`ddd/`)** changes using **Option 1 (Shared Public Count Endpoints + Initial DTO Enrichment)**:
1. Include `maleRegisteredCount` and `femaleRegisteredCount` in existing `EventInfoDto` / `EventResponseDto` responses so initial page/detail loads carry complete quota figures with zero extra HTTP requests.
2. Expose lightweight single and batch count endpoints (`GET /api/events/{id}/registration-counts` and `GET /api/events/registration-counts?ids=...`) that allow on-demand reloads or post-conflict reconciliation for both students and fanpage members without re-fetching heavy event metadata/relations.

---

## 2. Architecture & Data Flow

### 2.1 Database Query (`ddd-infrastructure`)
Add a single grouped JPQL query in `RegistrationJpaRepository`:
- `countActiveRegistrationsByEventIdsGroupedByGender(Collection<Long> eventIds)` groups active registrations (`r.status <> RegistrationStatusEnum.CANCELLED`) by `(r.id.eventId, UPPER(u.gender))` using a `LEFT JOIN r.user u`.
- A single SQL query returns all counts needed to derive:
  - `registeredCount`: sum of active registrations across all genders (`MALE`, `FEMALE`, `OTHER`, or `null`).
  - `maleRegisteredCount`: sum where `UPPER(gender) == 'MALE'`.
  - `femaleRegisteredCount`: sum where `UPPER(gender) == 'FEMALE'`.

Add lightweight event lookup queries in `EventJpaRepository` (without `@EntityGraph` joins on points/fanpage/criteria/school):
- `Optional<EventJpaEntity> findByIdAndIsActiveTrue(Long id)`
- `List<EventJpaEntity> findAllByIdInAndIsActiveTrue(Collection<Long> ids)`

### 2.2 Aggregation Helper, DTOs & Services (`ddd-application`)
- **Shared Aggregation Helper (`EventRegistrationCountHelper`):**
  - Eliminates duplicate `Object[]` row-parsing logic between `EventResponseEnricher` and `EventRegistrationCountQueryServiceImpl`.
  - Converts `(eventId, gender, count)` rows into `Map<Long, RegistrationCounts>` (`total`, `male`, `female`).
- **`EventInfoDto`:**
  - Add `Long maleRegisteredCount` and `Long femaleRegisteredCount` at the end of the canonical record.
  - Keep all overloaded backward-compatible constructors defaulting `maleRegisteredCount` and `femaleRegisteredCount` to `0L`.
  - Add `withRegistrationInfo(long count, long maleCount, long femaleCount, boolean followsFanpage, boolean full, boolean closed)` and delegate the existing 4-arg overload preserving existing gender counts (or `0L`).
- **`EventDtoMapper`:**
  - Default `maleRegisteredCount` and `femaleRegisteredCount` to `0L` in `toInfoDto(EventJpaEntity)`.
- **`EventResponseEnricher`:**
  - Upgrade `enrich(EventInfoDto, Long)` and `enrich(Page<EventInfoDto>, Long)` to use the grouped count helper in 1 SQL query so all event list/detail endpoints automatically return accurate `registeredCount`, `maleRegisteredCount`, and `femaleRegisteredCount`.
- **`EventRegistrationCountDto` & `EventRegistrationCountQueryService` (+ `EventRegistrationCountQueryServiceImpl`):**
  - Returns: `eventId`, `capacity`, `maleQuantity`, `femaleQuantity`, `genderConstraint`, `registeredCount`, `maleRegisteredCount`, `femaleRegisteredCount`, `isFull`, `isMaleFull`, `isFemaleFull`, `registrationClosed`.
  - Quota formulas (using `Clock` for `registrationClosed`):
    - `isFull = capacity != null && registeredCount >= capacity`
    - `isMaleFull = genderConstraint && maleQuantity != null && maleRegisteredCount >= maleQuantity`
    - `isFemaleFull = genderConstraint && femaleQuantity != null && femaleRegisteredCount >= femaleQuantity`
    - `registrationClosed = dateClose != null && !clock.instant().isBefore(dateClose)`
  - `getRegistrationCount(Long eventId)`: throws `ResourceNotFoundException` (`404`) if active event is not found.
  - `getRegistrationCounts(List<Long> ids)`: validates `ids` is non-null/non-empty, all values positive, max 100 distinct IDs (otherwise throws `BusinessException.withField("ids", ...)` -> `400`). Deduplicates while preserving order and omits missing/inactive event IDs so partial staleness does not break a full feed reload.

### 2.3 API Layer & Security (`ddd-api`)
- **`EventResponseDto`:**
  - Add `Long maleRegisteredCount` and `Long femaleRegisteredCount` at the end of the canonical record; update overloaded delegating constructors with `, 0L, 0L`.
- **`EventRegistrationCountResponseDto`:**
  - Mirrors `EventRegistrationCountDto` with `@JsonProperty("isFull")`, `@JsonProperty("isMaleFull")`, `@JsonProperty("isFemaleFull")` matching `EventResponseDto` Jackson naming conventions.
- **`EventApiMapper`:**
  - Add `EventRegistrationCountResponseDto toRegistrationCountResponseDto(EventRegistrationCountDto dto)`.
- **`EventController`:**
  - `@GetMapping("/{id:[0-9]+}/registration-counts")` -> `BaseResponse<EventRegistrationCountResponseDto>`
  - `@GetMapping("/registration-counts")` (`@RequestParam(required = false) List<Long> ids`) -> `BaseResponse<List<EventRegistrationCountResponseDto>>`
- **Security:**
  - `WebConfig.configurePathMatch` prefixes routes with `/api`.
  - Both routes resolve to `/api/events/{id}/registration-counts` and `/api/events/registration-counts`, which already match `GET` under `SecurityConstant.PUBLIC_ENDPOINTS` (`"/api/events/**"`) and do not match any protected override. Both students, fanpage members, admins, and guests can call them without PII exposure.

---

## 3. Verification Scope
- Repository-level aggregation verified through unit tests mocking `RegistrationJpaRepository` in `ddd-application`:
  - `EventResponseEnricherTest`: single event + page enrichment with `MALE`, `FEMALE`, `OTHER`/null rows.
  - `EventRegistrationCountQueryServiceImplTest`: single event lookup, missing/inactive `404`, batch deduplication & ordering, invalid/empty/oversized `ids` (`400`), quota flag combinations (`isFull`, `isMaleFull`, `isFemaleFull`, `registrationClosed`).
- API mapping and HTTP routing/validation verified in `ddd-api`:
  - `EventApiMapperTest`: gender count mapping on `EventResponseDto` and `EventRegistrationCountResponseDto`.
  - `EventControllerTest`: MockMvc verification of `GET /events/{id}/registration-counts`, `GET /events/registration-counts?ids=...`, `400` on invalid `ids`, `404` on missing event, and `GET /events/{id}` returning gender counts.
