package com.ddd.api.controller;

import com.ddd.api.common.BaseResponse;
import com.ddd.api.dto.user.req.StudentProfileCreateRequestDto;
import com.ddd.api.dto.user.res.StudentProfileResponseDto;
import com.ddd.api.exception.GlobalExceptionHandler;
import com.ddd.api.mapper.FanpageApiMapper;
import com.ddd.api.mapper.StaffProfileApiMapper;
import com.ddd.api.mapper.StudentProfileApiMapper;
import com.ddd.api.mapper.UserApiMapper;
import com.ddd.api.mapper.UserInfoApiMapper;
import com.ddd.application.dto.user.StudentProfileCreateDto;
import com.ddd.application.dto.user.StudentProfileSummaryDto;
import com.ddd.application.service.fanpage.FanpageQueryService;
import com.ddd.application.service.fanpage.FanpageRegistrationEligibilityService;
import com.ddd.application.service.user.AccountSecurityQueryService;
import com.ddd.application.service.user.AdminUserQueryService;
import com.ddd.application.service.user.UserCommandService;
import com.ddd.application.service.user.UserQueryService;
import com.ddd.application.service.userprofile.StaffProfileCreationService;
import com.ddd.application.service.userprofile.StudentProfileCommandService;
import com.ddd.domain.exception.DuplicateResourceException;
import com.ddd.domain.exception.ForbiddenException;
import com.ddd.domain.exception.StudentIdAlreadyExistsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class StudentProfileControllerTest {

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private AdminUserQueryService adminUserQueryService;

    @Mock
    private UserCommandService userCommandService;

    @Mock
    private AccountSecurityQueryService accountSecurityQueryService;

    @Mock
    private StaffProfileCreationService staffProfileCreationService;

    @Mock
    private StudentProfileCommandService studentProfileCommandService;

    @Mock
    private FanpageRegistrationEligibilityService fanpageRegistrationEligibilityService;

    @Mock
    private FanpageQueryService fanpageQueryService;

    @Mock
    private FanpageApiMapper fanpageApiMapper;

    @Mock
    private StudentProfileApiMapper studentProfileApiMapper;

    @Mock
    private StaffProfileApiMapper staffProfileApiMapper;

    @Mock
    private UserInfoApiMapper userInfoApiMapper;

    @Mock
    private UserApiMapper userApiMapper;

    @InjectMocks
    private UserController userController;

    @Test
    @DisplayName("createStudentProfile should delegate to StudentProfileCommandService and return response")
    void createStudentProfile_shouldReturnCreatedProfile() {
        StudentProfileCreateRequestDto req = new StudentProfileCreateRequestDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 2, "https://cdn.example/avatar.png");
        StudentProfileCreateDto createDto = new StudentProfileCreateDto(
                "An", "Nguyen", "MALE", "B2303832", 49, 5, 2, "https://cdn.example/avatar.png");
        StudentProfileSummaryDto summary = new StudentProfileSummaryDto(
                "an@student.ctu.edu.vn", Set.of("STUDENT"), "STUDENT", true,
                "An", "Nguyen", "B2303832", "MALE", 49, "https://cdn.example/avatar.png",
                null, "Information Technology", "7480201", "School of ICT", 2L, 5L);
        StudentProfileResponseDto res = new StudentProfileResponseDto(
                "an@student.ctu.edu.vn", Set.of("STUDENT"), "STUDENT", true,
                "An", "Nguyen", "B2303832", "MALE", "49", "https://cdn.example/avatar.png",
                null, "Information Technology", "7480201", "School of ICT", 2L, 5L);

        when(studentProfileApiMapper.toStudentProfileCreateDto(req)).thenReturn(createDto);
        when(studentProfileCommandService.createStudentProfile(createDto)).thenReturn(summary);
        when(studentProfileApiMapper.toStudentProfileResponseDto(summary)).thenReturn(res);

        BaseResponse<StudentProfileResponseDto> response = userController.createStudentProfile(req);

        assertNotNull(response);
        assertNotNull(response.data());
        assertEquals("B2303832", response.data().studentId());
        assertEquals(5L, response.data().majorId());
        verify(studentProfileCommandService).createStudentProfile(createDto);
    }

    @Test
    @DisplayName("createStudentProfile endpoint should require ROLE_STUDENT via @PreAuthorize")
    void createStudentProfile_shouldRequireStudentRoleAnnotation() throws NoSuchMethodException {
        Method method = UserController.class.getMethod("createStudentProfile", StudentProfileCreateRequestDto.class);
        PreAuthorize preAuthorize = method.getAnnotation(PreAuthorize.class);
        assertNotNull(preAuthorize);
        assertEquals("hasRole('STUDENT')", preAuthorize.value());
    }

    @Test
    @DisplayName("POST /users/me/student-profile returns 201 on valid payload")
    void postStudentProfile_returns201WhenValid() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        StudentProfileSummaryDto summary = new StudentProfileSummaryDto(
                "an@student.ctu.edu.vn", Set.of("STUDENT"), "STUDENT", true,
                "An", "Nguyen", "B2303832", "MALE", 49, null,
                null, "Information Technology", "7480201", "School of ICT", 2L, 5L);
        StudentProfileResponseDto res = new StudentProfileResponseDto(
                "an@student.ctu.edu.vn", Set.of("STUDENT"), "STUDENT", true,
                "An", "Nguyen", "B2303832", "MALE", "49", null,
                null, "Information Technology", "7480201", "School of ICT", 2L, 5L);

        when(studentProfileApiMapper.toStudentProfileCreateDto(any())).thenReturn(
                new StudentProfileCreateDto("An", "Nguyen", "MALE", "B2303832", 49, 5, 2, null));
        when(studentProfileCommandService.createStudentProfile(any(StudentProfileCreateDto.class))).thenReturn(summary);
        when(studentProfileApiMapper.toStudentProfileResponseDto(summary)).thenReturn(res);

        String json = """
                {
                  "firstName": "An",
                  "lastName": "Nguyen",
                  "gender": "MALE",
                  "studentId": "B2303832",
                  "kNumber": 49,
                  "majorId": 5,
                  "schoolId": 2
                }
                """;

        mvc.perform(post("/users/me/student-profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.studentId").value("B2303832"))
                .andExpect(jsonPath("$.data.majorId").value(5));
    }

    @Test
    @DisplayName("POST /users/me/student-profile returns 400 when validation fails")
    void postStudentProfile_returns400WhenInvalid() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        String invalidJson = """
                {
                  "firstName": "",
                  "lastName": "Nguyen",
                  "gender": "INVALID",
                  "studentId": "",
                  "kNumber": 0,
                  "majorId": null
                }
                """;

        mvc.perform(post("/users/me/student-profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.exceptionCode").value("000"));
        verifyNoInteractions(studentProfileCommandService);
    }

    @Test
    @DisplayName("POST /users/me/student-profile returns 403 and 409 codes on service exceptions")
    void postStudentProfile_mapsForbiddenAndConflictExceptions() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        when(studentProfileApiMapper.toStudentProfileCreateDto(any())).thenReturn(
                new StudentProfileCreateDto("An", "Nguyen", "MALE", "B2303832", 49, 5, null, null));
        when(studentProfileCommandService.createStudentProfile(any(StudentProfileCreateDto.class)))
                .thenThrow(new ForbiddenException("Only student accounts can create a student profile."))
                .thenThrow(DuplicateResourceException.withCode("STUDENT.003", "User already has a student profile."))
                .thenThrow(new StudentIdAlreadyExistsException("Student ID already exists"))
                .thenThrow(new DataIntegrityViolationException("uk_student_profile_student_id"))
                .thenThrow(new DataIntegrityViolationException("uk_student_profile_user_id"));

        String json = """
                {
                  "firstName": "An",
                  "lastName": "Nguyen",
                  "gender": "MALE",
                  "studentId": "B2303832",
                  "kNumber": 49,
                  "majorId": 5
                }
                """;

        mvc.perform(post("/users/me/student-profile").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.exceptionCode").value("002"));

        mvc.perform(post("/users/me/student-profile").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.exceptionCode").value("STUDENT.003"));

        mvc.perform(post("/users/me/student-profile").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.exceptionCode").value("STUDENT.002"));

        mvc.perform(post("/users/me/student-profile").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.exceptionCode").value("STUDENT.002"));

        mvc.perform(post("/users/me/student-profile").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.exceptionCode").value("STUDENT.003"));
    }
}
