package com.ddd.application.service.userprofile.impl;

import com.ddd.application.dto.user.StudentProfileCreateDto;
import com.ddd.application.dto.user.StudentProfileDto;
import com.ddd.application.dto.user.StudentProfileSummaryDto;
import com.ddd.application.mapper.StudentProfileDtoMapper;
import com.ddd.application.service.event.cache.RecommendationCacheService;
import com.ddd.domain.enums.RoleEnum;
import com.ddd.domain.exception.BusinessException;
import com.ddd.domain.exception.DuplicateResourceException;
import com.ddd.domain.exception.ForbiddenException;
import com.ddd.domain.exception.ResourceNotFoundException;
import com.ddd.domain.exception.StudentIdAlreadyExistsException;
import com.ddd.domain.exception.UnauthorizedException;
import com.ddd.domain.model.StudentProfile;
import com.ddd.domain.model.port.security.SecurityContextPort;
import com.ddd.domain.repository.StudentProfileRepository;
import com.ddd.infrastructure.entity.MajorJpaEntity;
import com.ddd.infrastructure.entity.RoleJpaEntity;
import com.ddd.infrastructure.entity.SchoolJpaEntity;
import com.ddd.infrastructure.entity.StudentProfileJpaEntity;
import com.ddd.infrastructure.entity.UserJpaEntity;
import com.ddd.infrastructure.repository.jpaRepository.MajorJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.StudentProfileJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentProfileCommandServiceTest {

    @Mock
    private StudentProfileRepository studentProfileRepository;

    @Spy
    private StudentProfileDtoMapper studentProfileDtoMapper = Mappers.getMapper(StudentProfileDtoMapper.class);

    @Mock
    private SecurityContextPort securityContextPort;

    @Mock
    private UserJpaRepository userJpaRepository;

    @Mock
    private StudentProfileJpaRepository studentProfileJpaRepository;

    @Mock
    private MajorJpaRepository majorJpaRepository;

    @Mock
    private RecommendationCacheService recommendationCacheService;

    @InjectMocks
    private StudentProfileCommandServiceImpl studentProfileCommandService;

    private MajorJpaEntity buildActiveMajor(Long majorId, Long schoolId) {
        SchoolJpaEntity school = new SchoolJpaEntity();
        school.setId(schoolId);
        school.setName("School of ICT");
        school.setIsActive(true);

        MajorJpaEntity major = new MajorJpaEntity();
        major.setId(majorId);
        major.setCode("7480201");
        major.setName("Information Technology");
        major.setIsActive(true);
        major.setSchool(school);
        return major;
    }

    private UserJpaEntity buildStudentUser(Long userId) {
        RoleJpaEntity role = new RoleJpaEntity();
        role.setId(2L);
        role.setName("STUDENT");

        UserJpaEntity user = new UserJpaEntity();
        user.setId(userId);
        user.setEmail("anb2303832@student.ctu.edu.vn");
        user.setFirstName("Old");
        user.setLastName("Name");
        user.setAvatarUrl("https://existing.example/avatar.png");
        user.setIsActive(true);
        user.setRoles(Set.of(role));
        return user;
    }

    @Test
    @DisplayName("createStudentProfile should persist user updates, create profile, and evict cache when valid")
    void shouldCreateStudentProfileSuccessfullyWhenValid() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);
        MajorJpaEntity major = buildActiveMajor(5L, 2L);

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                " An ",
                " Nguyen ",
                " male ",
                " b2303832 ",
                49,
                5,
                2,
                " https://cdn.example/new-avatar.png "
        );

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(false);
        when(studentProfileJpaRepository.existsByStudentIdIgnoreCase("B2303832")).thenReturn(false);
        when(majorJpaRepository.findById(5L)).thenReturn(Optional.of(major));
        when(userJpaRepository.save(any(UserJpaEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(studentProfileJpaRepository.save(any(StudentProfileJpaEntity.class))).thenAnswer(i -> {
            StudentProfileJpaEntity entity = i.getArgument(0);
            entity.setId(100L);
            return entity;
        });

        StudentProfileSummaryDto summary = studentProfileCommandService.createStudentProfile(dto);

        assertNotNull(summary);
        assertEquals("anb2303832@student.ctu.edu.vn", summary.email());
        assertEquals("An", summary.firstName());
        assertEquals("Nguyen", summary.lastName());
        assertEquals("MALE", summary.gender());
        assertEquals("B2303832", summary.studentId());
        assertEquals(49, summary.kNumber());
        assertEquals("https://cdn.example/new-avatar.png", summary.avatarUrl());
        assertEquals(5L, summary.majorId());
        assertEquals(2L, summary.schoolId());

        verify(userJpaRepository).save(user);
        verify(studentProfileJpaRepository).save(any(StudentProfileJpaEntity.class));
        verify(recommendationCacheService).evictAfterCommit(userId);
    }

    @Test
    @DisplayName("createStudentProfile should preserve existing avatarUrl when omitted")
    void shouldPreserveExistingAvatarWhenOmitted() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);
        MajorJpaEntity major = buildActiveMajor(5L, 2L);

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "FEMALE", "B2303832", 49, 5, null, "   "
        );

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(false);
        when(studentProfileJpaRepository.existsByStudentIdIgnoreCase("B2303832")).thenReturn(false);
        when(majorJpaRepository.findById(5L)).thenReturn(Optional.of(major));
        when(userJpaRepository.save(any(UserJpaEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(studentProfileJpaRepository.save(any(StudentProfileJpaEntity.class))).thenAnswer(i -> i.getArgument(0));

        StudentProfileSummaryDto summary = studentProfileCommandService.createStudentProfile(dto);

        assertEquals("https://existing.example/avatar.png", summary.avatarUrl());
    }

    @Test
    @DisplayName("createStudentProfile should throw UnauthorizedException when not authenticated")
    void shouldThrowUnauthorizedExceptionWhenNotAuthenticated() {
        when(securityContextPort.getCurrentUserId()).thenReturn(null);

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 2, null
        );

        assertThrows(UnauthorizedException.class, () -> studentProfileCommandService.createStudentProfile(dto));
        verifyNoInteractions(userJpaRepository, studentProfileJpaRepository, majorJpaRepository, recommendationCacheService);
    }

    @Test
    @DisplayName("createStudentProfile should throw ForbiddenException when user lacks STUDENT role")
    void shouldThrowForbiddenExceptionWhenNotStudentRole() {
        when(securityContextPort.getCurrentUserId()).thenReturn(10L);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(false);

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 2, null
        );

        assertThrows(ForbiddenException.class, () -> studentProfileCommandService.createStudentProfile(dto));
        verifyNoInteractions(userJpaRepository, studentProfileJpaRepository, majorJpaRepository, recommendationCacheService);
    }

    @Test
    @DisplayName("createStudentProfile should throw DuplicateResourceException with STUDENT.003 when user already has profile")
    void shouldThrowStudentProfileAlreadyExistsWhenUserAlreadyHasProfile() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(true);

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 2, null
        );

        DuplicateResourceException ex = assertThrows(
                DuplicateResourceException.class,
                () -> studentProfileCommandService.createStudentProfile(dto)
        );
        assertEquals("STUDENT.003", ex.getErrorCode());
        verify(userJpaRepository, never()).save(any());
        verify(studentProfileJpaRepository, never()).save(any());
    }

    @Test
    @DisplayName("createStudentProfile should throw StudentIdAlreadyExistsException when studentId exists")
    void shouldThrowStudentIdAlreadyExistsWhenDuplicate() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(false);
        when(studentProfileJpaRepository.existsByStudentIdIgnoreCase("B2303832")).thenReturn(true);

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", " b2303832 ", 49, 5, 2, null
        );

        assertThrows(StudentIdAlreadyExistsException.class, () -> studentProfileCommandService.createStudentProfile(dto));
        verify(userJpaRepository, never()).save(any());
        verify(studentProfileJpaRepository, never()).save(any());
    }

    @Test
    @DisplayName("createStudentProfile should throw ResourceNotFoundException when major not found")
    void shouldThrowResourceNotFoundWhenMajorMissing() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(false);
        when(studentProfileJpaRepository.existsByStudentIdIgnoreCase("B2303832")).thenReturn(false);
        when(majorJpaRepository.findById(99L)).thenReturn(Optional.empty());

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 99, null, null
        );

        assertThrows(ResourceNotFoundException.class, () -> studentProfileCommandService.createStudentProfile(dto));
        verify(studentProfileJpaRepository, never()).save(any());
    }

    @Test
    @DisplayName("createStudentProfile should throw BusinessException when major is inactive")
    void shouldThrowBusinessExceptionWhenMajorInactive() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);
        MajorJpaEntity major = buildActiveMajor(5L, 2L);
        major.setIsActive(false);

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(false);
        when(studentProfileJpaRepository.existsByStudentIdIgnoreCase("B2303832")).thenReturn(false);
        when(majorJpaRepository.findById(5L)).thenReturn(Optional.of(major));

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 2, null
        );

        assertThrows(BusinessException.class, () -> studentProfileCommandService.createStudentProfile(dto));
        verify(studentProfileJpaRepository, never()).save(any());
    }

    @Test
    @DisplayName("createStudentProfile should throw BusinessException when schoolId mismatches major school")
    void shouldThrowBusinessExceptionWhenSchoolMismatches() {
        Long userId = 10L;
        UserJpaEntity user = buildStudentUser(userId);
        MajorJpaEntity major = buildActiveMajor(5L, 2L);

        when(securityContextPort.getCurrentUserId()).thenReturn(userId);
        when(securityContextPort.hasRole(RoleEnum.STUDENT.name())).thenReturn(true);
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(user));
        when(studentProfileJpaRepository.existsByUserId(userId)).thenReturn(false);
        when(studentProfileJpaRepository.existsByStudentIdIgnoreCase("B2303832")).thenReturn(false);
        when(majorJpaRepository.findById(5L)).thenReturn(Optional.of(major));

        StudentProfileCreateDto dto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 999, null
        );

        assertThrows(BusinessException.class, () -> studentProfileCommandService.createStudentProfile(dto));
        verify(studentProfileJpaRepository, never()).save(any());
    }

    @Test
    @DisplayName("legacy createStudentProfile(StudentProfileDto, Long) should remain functional")
    void legacyCreateStudentProfileShouldDelegateToDomainRepository() {
        StudentProfileDto legacyDto = new StudentProfileDto("B2303832", 49, 5, 10);
        when(studentProfileRepository.existsByStudentId("B2303832")).thenReturn(false);

        studentProfileCommandService.createStudentProfile(legacyDto, 10L);

        verify(studentProfileRepository).save(any(StudentProfile.class), eq(10L));
    }
}
