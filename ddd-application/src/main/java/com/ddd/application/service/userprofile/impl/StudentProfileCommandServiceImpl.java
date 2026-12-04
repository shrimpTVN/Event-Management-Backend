package com.ddd.application.service.userprofile.impl;

import com.ddd.application.dto.user.StudentProfileCreateDto;
import com.ddd.application.dto.user.StudentProfileDto;
import com.ddd.application.dto.user.StudentProfileSummaryDto;
import com.ddd.application.mapper.StudentProfileDtoMapper;
import com.ddd.application.service.event.cache.RecommendationCacheService;
import com.ddd.application.service.userprofile.StudentProfileCommandService;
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
import com.ddd.infrastructure.entity.StudentProfileJpaEntity;
import com.ddd.infrastructure.entity.UserJpaEntity;
import com.ddd.infrastructure.repository.jpaRepository.MajorJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.StudentProfileJpaRepository;
import com.ddd.infrastructure.repository.jpaRepository.UserJpaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class StudentProfileCommandServiceImpl implements StudentProfileCommandService {
    private final StudentProfileRepository studentProfileRepository;
    private final StudentProfileDtoMapper studentProfileDtoMapper;
    private final SecurityContextPort securityContextPort;
    private final UserJpaRepository userJpaRepository;
    private final StudentProfileJpaRepository studentProfileJpaRepository;
    private final MajorJpaRepository majorJpaRepository;
    private final RecommendationCacheService recommendationCacheService;

    @Override
    public void createStudentProfile(StudentProfileDto studentProfileDto, Long userId) {
        if (studentProfileRepository.existsByStudentId(studentProfileDto.studentId())) {
            throw new StudentIdAlreadyExistsException("Student ID already exists");
        }
        StudentProfile studentProfile = studentProfileDtoMapper.toStudentProfile(studentProfileDto);
        studentProfileRepository.save(studentProfile, userId);
    }

    @Override
    public void createGoogleStudentProfile(String firstName, String lastName, String avatarUrl, Long userId) {
        if (studentProfileRepository.existsByUserId(userId)) {
            return;
        }
        StudentProfile studentProfile = new StudentProfile();
        studentProfile.assignUser(userId);
        studentProfileRepository.save(studentProfile, userId);
    }

    @Override
    public StudentProfileSummaryDto createStudentProfile(StudentProfileCreateDto dto) {
        if (dto == null) {
            throw new BusinessException("Student profile payload cannot be null");
        }

        Long currentUserId = securityContextPort.getCurrentUserId();
        if (currentUserId == null) {
            throw new UnauthorizedException("Authentication required to create a student profile");
        }

        if (!securityContextPort.hasRole(RoleEnum.STUDENT.name())) {
            throw new ForbiddenException("Only student accounts can create a student profile.");
        }

        UserJpaEntity user = userJpaRepository.findById(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + currentUserId));

        if (studentProfileJpaRepository.existsByUserId(currentUserId)) {
            throw DuplicateResourceException.withCode("STUDENT.003", "User already has a student profile.");
        }

        String normalizedStudentId = dto.studentId().trim().toUpperCase(Locale.ROOT);
        if (studentProfileJpaRepository.existsByStudentIdIgnoreCase(normalizedStudentId)) {
            throw new StudentIdAlreadyExistsException("Student ID '" + normalizedStudentId + "' already exists.");
        }

        MajorJpaEntity major = majorJpaRepository.findById(Long.valueOf(dto.majorId()))
                .orElseThrow(() -> new ResourceNotFoundException("Major not found with id: " + dto.majorId()));
        if (!Boolean.TRUE.equals(major.getIsActive())) {
            throw new BusinessException("Selected major is not active");
        }
        if (major.getSchool() == null || !Boolean.TRUE.equals(major.getSchool().getIsActive())) {
            throw new BusinessException("Selected major's school is not active");
        }
        if (dto.schoolId() != null && !major.getSchool().getId().equals(Long.valueOf(dto.schoolId()))) {
            throw new BusinessException("Selected major does not belong to the selected school");
        }

        user.setFirstName(dto.firstName().trim());
        user.setLastName(dto.lastName().trim());
        user.setGender(dto.gender().trim().toUpperCase(Locale.ROOT));
        if (dto.avatarUrl() != null && !dto.avatarUrl().isBlank()) {
            user.setAvatarUrl(dto.avatarUrl().trim());
        }
        userJpaRepository.save(user);

        StudentProfileJpaEntity profile = new StudentProfileJpaEntity();
        profile.setUser(user);
        profile.setStudentId(normalizedStudentId);
        profile.setKNumber(dto.kNumber());
        profile.setMajor(major);

        StudentProfileJpaEntity savedProfile = studentProfileJpaRepository.save(profile);
        recommendationCacheService.evictAfterCommit(currentUserId);
        log.info("Student profile created successfully for user id: {}, studentId: {}", currentUserId, normalizedStudentId);

        return studentProfileDtoMapper.toStudentProfileSummaryDto(savedProfile);
    }
}
