# Create Student Profile API Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `executing-plans` or `subagent-driven-development` to implement this plan task-by-task after user approval (`approved`). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Define and implement `POST /users/me/student-profile` (authenticated `ROLE_STUDENT` self-service creation) in `ddd/` inside the existing `StudentProfileCommandService` so students can create their initial student profile with `studentId`, `kNumber`, `majorId`, optional `schoolId` / `avatarUrl`, and basic user info (`firstName`, `lastName`, `gender`), returning HTTP 201 with `BaseResponse<StudentProfileResponseDto>`.

**Architecture:** Add a dedicated flat creation request DTO (`StudentProfileCreateRequestDto`) and application command DTO (`StudentProfileCreateDto`), and define `StudentProfileSummaryDto createStudentProfile(StudentProfileCreateDto dto)` inside the existing `StudentProfileCommandService` / `StudentProfileCommandServiceImpl` (preserving existing `createStudentProfile(StudentProfileDto, Long)` and `createGoogleStudentProfile(...)` methods). Validate `ROLE_STUDENT`, duplicate user profile (`409` / `STUDENT.003`), duplicate `studentId` (`409` / `STUDENT.002`), and active major/school consistency inside one `@Transactional` boundary, backed by DB unique constraints on `student_profiles` and recommendation cache eviction after commit. Keep `PUT /users/me/profile` backward-compatible.

**Tech Stack:** Spring Boot 3 / Spring Security (`@EnableMethodSecurity`, `SecurityContextPort`), Jakarta Bean Validation, Spring Data JPA / PostgreSQL, MapStruct, JUnit 5, Mockito.

---

## Contract Summary

- **Endpoint:** `POST /users/me/student-profile` (HTTP `201 Created`)
- **Security:**
  - Included in `SecurityConstant.SECURE_ENDPOINTS` (`"/users/me/student-profile"`, `"/api/users/me/student-profile"`)
  - Protected by `@PreAuthorize("hasRole('STUDENT')")` on `UserController.createStudentProfile(...)` and defense-in-depth `securityContextPort.hasRole(RoleEnum.STUDENT.name())` in `StudentProfileCommandServiceImpl.createStudentProfile(StudentProfileCreateDto)` (`403 Forbidden` if user lacks `STUDENT` role; `401 Unauthorized` if unauthenticated).
- **Request Body (`StudentProfileCreateRequestDto` — Flat DTO):**
  - `firstName`: `@NotBlank @Size(max = 100)` (trimmed, persisted to `UserJpaEntity`)
  - `lastName`: `@NotBlank @Size(max = 100)` (trimmed, persisted to `UserJpaEntity`)
  - `gender`: `@NotBlank @Pattern(regexp = "^(MALE|FEMALE|OTHER)$")` (normalized uppercase, persisted to `UserJpaEntity`)
  - `studentId`: `@NotBlank @Size(max = 50)` (trimmed + uppercased, unique across `student_profiles`)
  - `kNumber`: `@NotNull @Positive @Max(100)`
  - `majorId`: `@NotNull @Positive` (must exist and be active, with active parent school)
  - `schoolId`: optional `@Positive` (if provided, must match `major.getSchool().getId()`)
  - `avatarUrl`: optional `@Size(max = 2048)` (if non-blank, trimmed and persisted to `UserJpaEntity`; if null/blank, preserves existing `user.getAvatarUrl()`)
- **Identity & Protected Fields:** Target user is resolved exclusively via `SecurityContextPort.getCurrentUserId()`. Email, password, roles, `providerId`, and `isActive` are never modified by this endpoint.
- **Response:** `201 Created` with `BaseResponse<StudentProfileResponseDto>` (reusing `StudentProfileDtoMapper` and `StudentProfileApiMapper`).
- **Error Mapping:**
  - `400 Bad Request` (`000` / `101`): validation errors, inactive major/school, or `majorId` not belonging to `schoolId`
  - `401 Unauthorized` (`001`): missing/invalid JWT
  - `403 Forbidden` (`002`): authenticated user without `ROLE_STUDENT`
  - `404 Not Found` (`007`): user or major not found
  - `409 Conflict` (`STUDENT.003`): user already has a student profile
  - `409 Conflict` (`STUDENT.002`): `studentId` already exists (precheck or `uk_student_profile_student_id` constraint violation)
- **Neighboring Endpoints:** `PUT /users/me/profile` and `AuthServiceImpl.createUser(...)` (which calls `createStudentProfile(StudentProfileDto, Long)`) remain unchanged.

---

## File Map

- **Modify:** `ddd-infrastructure/src/main/java/com/ddd/infrastructure/constant/SecurityConstant.java`
- **Modify:** `ddd-infrastructure/src/main/java/com/ddd/infrastructure/entity/StudentProfileJpaEntity.java`
- **Modify:** `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/StudentProfileJpaRepository.java`
- **Modify:** `ddd-api/src/main/java/com/ddd/api/exception/GlobalExceptionHandler.java`
- **Create:** `ddd-application/src/main/java/com/ddd/application/dto/user/StudentProfileCreateDto.java`
- **Modify:** `ddd-application/src/main/java/com/ddd/application/service/userprofile/StudentProfileCommandService.java`
- **Modify:** `ddd-application/src/main/java/com/ddd/application/service/userprofile/impl/StudentProfileCommandServiceImpl.java`
- **Create:** `ddd-api/src/main/java/com/ddd/api/dto/user/req/StudentProfileCreateRequestDto.java`
- **Modify:** `ddd-api/src/main/java/com/ddd/api/mapper/StudentProfileApiMapper.java`
- **Modify:** `ddd-api/src/main/java/com/ddd/api/controller/UserController.java`
- **Create:** `ddd-application/src/test/java/com/ddd/application/service/userprofile/impl/StudentProfileCommandServiceTest.java`
- **Create:** `ddd-api/src/test/java/com/ddd/api/controller/StudentProfileControllerTest.java`
- **Modify (if needed for `@InjectMocks` completeness):** `ddd-api/src/test/java/com/ddd/api/controller/StaffProfileControllerTest.java`, `ddd-api/src/test/java/com/ddd/api/controller/UserSecurityControllerTest.java`, `ddd-api/src/test/java/com/ddd/api/controller/AdminUserControllerTest.java`
- **Modify (test):** `ddd-api/src/test/java/com/ddd/api/exception/RegistrationConcurrencyExceptionHandlerTest.java` (or dedicated exception handler test)

---

### Task 1: Persistence Constraints, Repository Query, Security Routes & Constraint Translation

**Files:**
- Modify: `ddd-infrastructure/src/main/java/com/ddd/infrastructure/entity/StudentProfileJpaEntity.java`
- Modify: `ddd-infrastructure/src/main/java/com/ddd/infrastructure/repository/jpaRepository/StudentProfileJpaRepository.java`
- Modify: `ddd-infrastructure/src/main/java/com/ddd/infrastructure/constant/SecurityConstant.java`
- Modify: `ddd-api/src/main/java/com/ddd/api/exception/GlobalExceptionHandler.java`

- [ ] **Step 1: Add unique constraints to `StudentProfileJpaEntity`**
  Update `@Table` on `StudentProfileJpaEntity` to declare `uk_student_profile_user_id` (`user_id`) and `uk_student_profile_student_id` (`student_id`), matching `FanpageAdminProfileJpaEntity`:
  ```java
  @Table(
          name = "student_profiles",
          uniqueConstraints = {
                  @UniqueConstraint(name = "uk_student_profile_user_id", columnNames = "user_id"),
                  @UniqueConstraint(name = "uk_student_profile_student_id", columnNames = "student_id")
          }
  )
  ```
- [ ] **Step 2: Add case-insensitive duplicate check to `StudentProfileJpaRepository`**
  Add `boolean existsByStudentIdIgnoreCase(String studentId);` to `StudentProfileJpaRepository`.
- [ ] **Step 3: Register route in `SecurityConstant.SECURE_ENDPOINTS`**
  Add `"/users/me/student-profile"` and `"/api/users/me/student-profile"` to `SecurityConstant.SECURE_ENDPOINTS`.
- [ ] **Step 4: Translate student profile unique constraint violations in `GlobalExceptionHandler.handleDataIntegrityViolation`**
  Add branches before the generic `DUPLICATE_RESOURCE` fallback:
  - `msg.contains("uk_student_profile_student_id")` → `ErrorCodeEnum.STUDENT_ID_DUPLICATE` (`STUDENT.002`, `HttpStatus.CONFLICT`)
  - `msg.contains("uk_student_profile_user_id")` → `ErrorCodeEnum.STUDENT_USER_ALREADY_LINKED` (`STUDENT.003`, `HttpStatus.CONFLICT`)
- [ ] **Step 5: Run compilation check**
  Run: `mvn -f ddd/pom.xml test-compile`
  Expected: `BUILD SUCCESS`

---

### Task 2: Application DTO & `StudentProfileCommandService.createStudentProfile`

**Files:**
- Create: `ddd-application/src/main/java/com/ddd/application/dto/user/StudentProfileCreateDto.java`
- Modify: `ddd-application/src/main/java/com/ddd/application/service/userprofile/StudentProfileCommandService.java`
- Modify: `ddd-application/src/main/java/com/ddd/application/service/userprofile/impl/StudentProfileCommandServiceImpl.java`
- Create: `ddd-application/src/test/java/com/ddd/application/service/userprofile/impl/StudentProfileCommandServiceTest.java`

- [ ] **Step 1: Create `StudentProfileCreateDto`**
  ```java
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
  ```
- [ ] **Step 2: Add `createStudentProfile(StudentProfileCreateDto)` to `StudentProfileCommandService`**
  Keep existing `createStudentProfile(StudentProfileDto, Long)` and `createGoogleStudentProfile(...)` untouched, and add:
  ```java
  StudentProfileSummaryDto createStudentProfile(StudentProfileCreateDto dto);
  ```
- [ ] **Step 3: Implement `createStudentProfile(StudentProfileCreateDto)` in `StudentProfileCommandServiceImpl`**
  Add dependencies (`SecurityContextPort`, `UserJpaRepository`, `StudentProfileJpaRepository`, `MajorJpaRepository`, `RecommendationCacheService`) alongside existing `StudentProfileRepository` and `StudentProfileDtoMapper`.
  In `public StudentProfileSummaryDto createStudentProfile(StudentProfileCreateDto dto)` (covered by class-level `@Transactional`):
  1. Resolve `currentUserId = securityContextPort.getCurrentUserId()`; if `null` → throw `UnauthorizedException("Authentication required to create a student profile")`.
  2. Enforce student role: if `!securityContextPort.hasRole(RoleEnum.STUDENT.name())` → throw `ForbiddenException("Only student accounts can create a student profile.")`.
  3. Load `UserJpaEntity user = userJpaRepository.findById(currentUserId).orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + currentUserId))`.
  4. Duplicate user-profile precheck: if `studentProfileJpaRepository.existsByUserId(currentUserId)` → throw `DuplicateResourceException.withCode("STUDENT.003", "User already has a student profile.")`.
  5. Normalize `studentId = dto.studentId().trim().toUpperCase(Locale.ROOT)`; if `studentProfileJpaRepository.existsByStudentIdIgnoreCase(normalizedStudentId)` → throw `StudentIdAlreadyExistsException("Student ID '" + normalizedStudentId + "' already exists.")`.
  6. Validate major & school (matching `UserCommandServiceImpl.updateProfileFields` rules):
     - Load `MajorJpaEntity major = majorJpaRepository.findById(Long.valueOf(dto.majorId())).orElseThrow(() -> new ResourceNotFoundException("Major not found with id: " + dto.majorId()))`
     - Verify `Boolean.TRUE.equals(major.getIsActive())` → else `BusinessException("Selected major is not active")`
     - Verify `major.getSchool() != null && Boolean.TRUE.equals(major.getSchool().getIsActive())` → else `BusinessException("Selected major's school is not active")`
     - If `dto.schoolId() != null` and `!major.getSchool().getId().equals(Long.valueOf(dto.schoolId()))` → throw `BusinessException("Selected major does not belong to the selected school")`
  7. Update allowed user fields:
     - `user.setFirstName(dto.firstName().trim())`
     - `user.setLastName(dto.lastName().trim())`
     - `user.setGender(dto.gender().trim().toUpperCase(Locale.ROOT))`
     - If `dto.avatarUrl() != null && !dto.avatarUrl().isBlank()`: `user.setAvatarUrl(dto.avatarUrl().trim())`
     - `userJpaRepository.save(user)`
  8. Create and save `StudentProfileJpaEntity`:
     - `profile.setUser(user)`
     - `profile.setStudentId(normalizedStudentId)`
     - `profile.setKNumber(dto.kNumber())`
     - `profile.setMajor(major)`
     - `StudentProfileJpaEntity saved = studentProfileJpaRepository.save(profile)`
  9. Call `recommendationCacheService.evictAfterCommit(currentUserId)` and return `studentProfileDtoMapper.toStudentProfileSummaryDto(saved)`.
- [ ] **Step 4: Write unit tests in `StudentProfileCommandServiceTest`**
  Cover:
  - Successful creation (with and without `avatarUrl`, trimming/uppercasing `studentId`, school match, cache eviction)
  - Unauthenticated user (`UnauthorizedException`)
  - Non-student role (`ForbiddenException`)
  - Missing user (`ResourceNotFoundException`)
  - Existing student profile for user (`DuplicateResourceException` with code `"STUDENT.003"`, no saves)
  - Duplicate `studentId` (`StudentIdAlreadyExistsException`, no saves)
  - Missing major (`ResourceNotFoundException`), inactive major, inactive school, mismatched `schoolId` (`BusinessException`)
  - Existing `createStudentProfile(StudentProfileDto, Long)` regression behavior
- [ ] **Step 5: Run `StudentProfileCommandServiceTest`**
  Run: `mvn -f ddd/pom.xml -pl ddd-application -am test -Dtest=StudentProfileCommandServiceTest`
  Expected: All tests PASS.

---

### Task 3: API DTO, Mapper & `UserController` Endpoint

**Files:**
- Create: `ddd-api/src/main/java/com/ddd/api/dto/user/req/StudentProfileCreateRequestDto.java`
- Modify: `ddd-api/src/main/java/com/ddd/api/mapper/StudentProfileApiMapper.java`
- Modify: `ddd-api/src/main/java/com/ddd/api/controller/UserController.java`
- Create: `ddd-api/src/test/java/com/ddd/api/controller/StudentProfileControllerTest.java`
- Modify (if needed): `ddd-api/src/test/java/com/ddd/api/controller/StaffProfileControllerTest.java`, `UserSecurityControllerTest.java`, `AdminUserControllerTest.java`

- [ ] **Step 1: Create `StudentProfileCreateRequestDto`**
  ```java
  package com.ddd.api.dto.user.req;

  import jakarta.validation.constraints.Max;
  import jakarta.validation.constraints.NotBlank;
  import jakarta.validation.constraints.NotNull;
  import jakarta.validation.constraints.Pattern;
  import jakarta.validation.constraints.Positive;
  import jakarta.validation.constraints.Size;

  public record StudentProfileCreateRequestDto(
          @NotBlank(message = "First name is required") @Size(max = 100) String firstName,
          @NotBlank(message = "Last name is required") @Size(max = 100) String lastName,
          @NotBlank(message = "Gender is required")
          @Pattern(regexp = "^(MALE|FEMALE|OTHER)$", message = "Gender must be MALE, FEMALE, or OTHER")
          String gender,
          @NotBlank(message = "Student ID is required") @Size(max = 50) String studentId,
          @NotNull(message = "Cohort kNumber is required") @Positive @Max(100) Integer kNumber,
          @NotNull(message = "Major ID is required") @Positive Integer majorId,
          @Positive Integer schoolId,
          @Size(max = 2048) String avatarUrl
  ) {
  }
  ```
- [ ] **Step 2: Add mapper method to `StudentProfileApiMapper`**
  Add `StudentProfileCreateDto toStudentProfileCreateDto(StudentProfileCreateRequestDto request);`.
- [ ] **Step 3: Wire `POST /users/me/student-profile` in `UserController`**
  Inject `StudentProfileCommandService studentProfileCommandService;` and add:
  ```java
  @PostMapping("/me/student-profile")
  @PreAuthorize("hasRole('STUDENT')")
  @ResponseStatus(HttpStatus.CREATED)
  public BaseResponse<StudentProfileResponseDto> createStudentProfile(
          @RequestBody @Valid StudentProfileCreateRequestDto requestDto) {
      StudentProfileSummaryDto summary = studentProfileCommandService.createStudentProfile(
              studentProfileApiMapper.toStudentProfileCreateDto(requestDto));
      return BaseResponse.of(studentProfileApiMapper.toStudentProfileResponseDto(summary));
  }
  ```
- [ ] **Step 4: Add controller & exception tests**
  - Create `StudentProfileControllerTest` testing delegation to `StudentProfileApiMapper` and `StudentProfileCommandService.createStudentProfile(StudentProfileCreateDto)` and returning `BaseResponse<StudentProfileResponseDto>`, plus validation & `@PreAuthorize` checks.
  - Add `@Mock private StudentProfileCommandService studentProfileCommandService;` to existing `UserController` `@InjectMocks` test classes if needed for clean injection.
  - Add test cases in `GlobalExceptionHandler` test suite verifying `uk_student_profile_student_id` → `409` / `STUDENT.002` and `uk_student_profile_user_id` → `409` / `STUDENT.003`.
- [ ] **Step 5: Run full backend verification**
  Run: `mvn -f ddd/pom.xml test`
  Expected: All unit & controller tests PASS without skipped or relaxed assertions.
