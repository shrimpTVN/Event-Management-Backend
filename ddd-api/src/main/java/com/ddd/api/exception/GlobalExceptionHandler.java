package com.ddd.api.exception;


import com.ddd.api.common.BaseResponse;
import com.ddd.api.common.enums.ErrorCodeEnum;
import com.ddd.domain.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

//import org.springframework.security.access.AccessDeniedException;

/// **
// * Centralized exception handler for all REST controllers.
// *
// * <p>HTTP status mapping:
// * <ul>
// *   <li>400 Bad Request              — {@link IllegalArgumentException}, {@link MethodArgumentNotValidException}, {@link HandlerMethodValidationException}</li>
// *   <li>401 Unauthorized             — {@link UnauthorizedException}</li>
// *   <li>403 Forbidden                — {@link AccessDeniedException}</li>
// *   <li>404 Not Found                — {@link ResourceNotFoundException}</li>
// *   <li>409 Conflict                 — {@link ConcurrentSeatBookingException}, {@link DuplicateResourceException}</li>
// *   <li>422 Unprocessable Entity     — {@link BusinessRuleException}</li>
// *   <li>502 Bad Gateway              — {@link PaymentException}</li>
// *   <li>500 Internal Server Error    — all other {@link Exception}</li>
// * </ul>
// */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private ResponseEntity<Object> wrapWithResponse(String code, String message, HttpStatus status) {
        return ResponseEntity.status(status).body(BaseResponse.error(code, message));
    }

    private <T> ResponseEntity<Object> wrapWithResponse(String code, String message, T data, HttpStatus status) {
        return ResponseEntity.status(status).body(BaseResponse.error(code, message, data));
    }

    // 400 Bad Request
    /**
     * Missing or malformed HTTP request body (e.g. invalid JSON, missing required body).
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Object> handleHttpMessageNotReadableException(
            HttpMessageNotReadableException exception, WebRequest webRequest) {
        log.warn("Http message not readable [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.VALIDATION_ERROR.getCode(),
                "Required request body is missing or malformed",
                ErrorCodeEnum.VALIDATION_ERROR.getStatus());
    }

    /**
     * Bean-validation failures on @RequestBody (e.g. @NotNull, @Size).
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleMethodArgumentException(
            MethodArgumentNotValidException exception) {
        Map<String, String> errors = new HashMap<>();
        List<FieldError> fieldErrorList = exception.getBindingResult().getFieldErrors();
        fieldErrorList.forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));
        log.warn("Method Argument Not Valid occurred: {}", errors, exception);
        String summary = errors.isEmpty()
                ? ErrorCodeEnum.VALIDATION_ERROR.getDefaultMessage()
                : String.join("; ", errors.values());
        return wrapWithResponse(ErrorCodeEnum.VALIDATION_ERROR.getCode(), summary, errors, ErrorCodeEnum.VALIDATION_ERROR.getStatus());
    }

    /**
     * Constraint-validation failures on @PathVariable / @RequestParam.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Object> handleMethodException(
            HandlerMethodValidationException exception) {
        Map<String, String> errors = new HashMap<>();
        List<ParameterValidationResult> results = exception.getParameterValidationResults();

        results.forEach(result -> {
            String paramName = result.getMethodParameter().getParameterName();
            String combinedMsg = result.getResolvableErrors()
                    .stream()
                    .map(MessageSourceResolvable::getDefaultMessage)
                    .collect(Collectors.joining(", "));
            errors.put(paramName, combinedMsg);
        });
        log.warn("Method Validation occurred: {}", errors, exception);
        String summary = errors.isEmpty()
                ? ErrorCodeEnum.VALIDATION_ERROR.getDefaultMessage()
                : String.join("; ", errors.values());
        return wrapWithResponse(ErrorCodeEnum.VALIDATION_ERROR.getCode(),
                summary, errors, ErrorCodeEnum.VALIDATION_ERROR.getStatus());
    }

    /**
     * General bad-input from service layer.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Object> handleBadRequest(
            IllegalArgumentException exception, WebRequest webRequest) {
        log.warn("Bad request [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(ErrorCodeEnum.VALIDATION_ERROR.getCode(),
                exception.getMessage(), ErrorCodeEnum.VALIDATION_ERROR.getStatus());
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Object> handleBadCredentialsException(
            BadCredentialsException exception, WebRequest webRequest){
        log.warn("Bad credentials [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.AUTH_INVALID_CREDENTIALS.getCode(),
                ErrorCodeEnum.AUTH_INVALID_CREDENTIALS.getDefaultMessage(),
                ErrorCodeEnum.AUTH_INVALID_CREDENTIALS.getStatus());
    }

    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<Object> handleDisabledException(
            DisabledException exception, WebRequest webRequest){
        log.warn("Disabled account login [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.AUTH_INACTIVE_USER.getCode(),
                ErrorCodeEnum.AUTH_INACTIVE_USER.getDefaultMessage(),
                ErrorCodeEnum.AUTH_INACTIVE_USER.getStatus());
    }

    @ExceptionHandler(InvalidOldPasswordException.class)
    public ResponseEntity<Object> handleInvalidOldPasswordException(
            InvalidOldPasswordException exception, WebRequest webRequest){
        log.warn("Invalid old password [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.AUTH_INVALID_OLD_PASSWORD.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.AUTH_INVALID_OLD_PASSWORD.getDefaultMessage(),
                ErrorCodeEnum.AUTH_INVALID_OLD_PASSWORD.getStatus());
    }

    @ExceptionHandler(StudentIdAlreadyExistsException.class)
    public ResponseEntity<Object> handleStudentIdAlreadyExistsException(
            StudentIdAlreadyExistsException exception, WebRequest webRequest){
        log.warn("Student ID already exists [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.STUDENT_ID_DUPLICATE.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.STUDENT_ID_DUPLICATE.getDefaultMessage(),
                ErrorCodeEnum.STUDENT_ID_DUPLICATE.getStatus());
    }

    @ExceptionHandler(EventAttendanceException.class)
    public ResponseEntity<Object> handleEventAttendanceException(
            EventAttendanceException exception, WebRequest webRequest){
        log.warn("Event attendance exception [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        String code = exception.getErrorCode() != null ? exception.getErrorCode() : ErrorCodeEnum.EVENT_ATTENDANCE_ERROR.getCode();
        return wrapWithResponse(
                code,
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.EVENT_ATTENDANCE_ERROR.getDefaultMessage(),
                ErrorCodeEnum.EVENT_ATTENDANCE_ERROR.getStatus());
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Object> handleBusinessException(BusinessException exception, WebRequest webRequest){
        log.warn("Business exception [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        String code = exception.getErrorCode() != null ? exception.getErrorCode() : ErrorCodeEnum.BUSINESS_RULE_VIOLATION.getCode();
        String message = exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.BUSINESS_RULE_VIOLATION.getDefaultMessage();
        Map<String, String> fieldErrors = exception.getFieldErrors();
        if (fieldErrors != null && !fieldErrors.isEmpty()) {
            return wrapWithResponse(
                    code,
                    message,
                    fieldErrors,
                    ErrorCodeEnum.BUSINESS_RULE_VIOLATION.getStatus());
        }
        return wrapWithResponse(
                code,
                message,
                ErrorCodeEnum.BUSINESS_RULE_VIOLATION.getStatus());
    }

    //     401 Unauthorized
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<Object> handleUnauthorized(
            UnauthorizedException exception, WebRequest webRequest) {
        log.warn("Unauthorized [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        String message = (exception.getMessage() != null && !exception.getMessage().isBlank())
                ? exception.getMessage()
                : ErrorCodeEnum.UNAUTHORIZED_ERROR.getDefaultMessage();
        return wrapWithResponse(ErrorCodeEnum.UNAUTHORIZED_ERROR.getCode(),
                message,
                ErrorCodeEnum.UNAUTHORIZED_ERROR.getStatus());
    }

    @ExceptionHandler(AuthException.class)
    public ResponseEntity<Object> handleAuthException(
            AuthException exception, WebRequest webRequest) {
        log.warn("Auth exception [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.AUTH_EXPIRED_REVOKED_TOKEN.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.AUTH_EXPIRED_REVOKED_TOKEN.getDefaultMessage(),
                ErrorCodeEnum.AUTH_EXPIRED_REVOKED_TOKEN.getStatus());
    }

    // 403 Forbidden
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDeniedException(
            AccessDeniedException exception, WebRequest webRequest) {
        log.warn("Access denied [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.ACCESS_DENIED_ERROR.getCode(),
                ErrorCodeEnum.ACCESS_DENIED_ERROR.getDefaultMessage(),
                ErrorCodeEnum.ACCESS_DENIED_ERROR.getStatus()
                );
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Object> handleForbiddenException(
            ForbiddenException exception, WebRequest webRequest) {
        log.warn("Forbidden [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.ACCESS_DENIED_ERROR.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.ACCESS_DENIED_ERROR.getDefaultMessage(),
                ErrorCodeEnum.ACCESS_DENIED_ERROR.getStatus());
    }

    @ExceptionHandler(StudentProfileRequiredException.class)
    public ResponseEntity<Object> handleStudentProfileRequiredException(
            StudentProfileRequiredException exception, WebRequest webRequest) {
        log.warn("Student profile required [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.STUDENT_PROFILE_REQUIRED.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.STUDENT_PROFILE_REQUIRED.getDefaultMessage(),
                ErrorCodeEnum.STUDENT_PROFILE_REQUIRED.getStatus());
    }

    @ExceptionHandler(FanpageAdminProfileRequiredException.class)
    public ResponseEntity<Object> handleFanpageAdminProfileRequiredException(
            FanpageAdminProfileRequiredException exception, WebRequest webRequest) {
        log.warn("Fanpage admin profile required [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.FANPAGE_ADMIN_PROFILE_REQUIRED.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.FANPAGE_ADMIN_PROFILE_REQUIRED.getDefaultMessage(),
                ErrorCodeEnum.FANPAGE_ADMIN_PROFILE_REQUIRED.getStatus());
    }

    // 405 Method Not Allowed
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Object> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception, WebRequest webRequest) {
        log.warn("Method not allowed [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.METHOD_NOT_ALLOWED.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.METHOD_NOT_ALLOWED.getDefaultMessage(),
                ErrorCodeEnum.METHOD_NOT_ALLOWED.getStatus());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 404 Not Found
    // ─────────────────────────────────────────────────────────────────────────

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Object> handleNotFound(
            NoResourceFoundException exception, WebRequest webRequest) {
        log.warn("Resource not found [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(ErrorCodeEnum.NOT_FOUND_ERROR.getCode(),
                ErrorCodeEnum.NOT_FOUND_ERROR.getDefaultMessage(),
                ErrorCodeEnum.NOT_FOUND_ERROR.getStatus());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Object> handleResourceNotFound(
            ResourceNotFoundException exception, WebRequest webRequest) {
        log.warn("Resource not found [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(ErrorCodeEnum.RESOURCE_NOT_FOUND.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.RESOURCE_NOT_FOUND.getDefaultMessage(),
                ErrorCodeEnum.RESOURCE_NOT_FOUND.getStatus());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 409 Conflict
    // ─────────────────────────────────────────────────────────────────────────

    @ExceptionHandler(EventFullException.class)
    public ResponseEntity<Object> handleEventFull(HttpServletRequest request) {
        log.info("Event registration full [{}]", request.getRequestURI());
        ErrorCodeEnum error = ErrorCodeEnum.EVENT_FULL;
        return wrapWithResponse(error.getCode(), error.getDefaultMessage(), error.getStatus());
    }

    @ExceptionHandler(EventGenderFullException.class)
    public ResponseEntity<Object> handleEventGenderFull(EventGenderFullException exception, HttpServletRequest request) {
        log.info("Event gender quota full [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorCodeEnum error = ErrorCodeEnum.EVENT_GENDER_FULL;
        String message = exception.getMessage() != null ? exception.getMessage() : error.getDefaultMessage();
        return wrapWithResponse(error.getCode(), message, error.getStatus());
    }

    @ExceptionHandler({PessimisticLockingFailureException.class, OptimisticLockingFailureException.class})
    public ResponseEntity<Object> handleLockFailure(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        log.warn("Database lock contention [{}]", path);
        String message = path.startsWith("/registrations/")
                ? "Registration is busy. Please try again." : "Resource is busy. Please try again.";
        return wrapWithResponse(ErrorCodeEnum.CONCURRENT_MODIFICATION.getCode(), message, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(EventRegistrationException.class)
    public  ResponseEntity<Object> handleEventRegistrationException(EventRegistrationException exception,
                                                                   WebRequest webRequest){
        log.warn("Event registration exception [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        String code = exception.getErrorCode() != null ? exception.getErrorCode() : ErrorCodeEnum.EVENT_REGISTRATION_ERROR.getCode();
        return wrapWithResponse(code,
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.EVENT_REGISTRATION_ERROR.getDefaultMessage(),
                ErrorCodeEnum.EVENT_REGISTRATION_ERROR.getStatus());
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<Object> handleDuplicateResource(
            DuplicateResourceException exception, WebRequest webRequest) {
        log.warn("Duplicate resource [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        String code = exception.getErrorCode() != null ? exception.getErrorCode() : ErrorCodeEnum.DUPLICATE_RESOURCE.getCode();
        return wrapWithResponse(code,
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.DUPLICATE_RESOURCE.getDefaultMessage(),
                ErrorCodeEnum.DUPLICATE_RESOURCE.getStatus());
    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // 422 Unprocessable Entity
//    // ─────────────────────────────────────────────────────────────────────────
//
//    /** Valid request but violates a domain business rule. */
//    @ExceptionHandler(BusinessRuleException.class)
//    public ResponseEntity<ErrorResponseDto> handleBusinessRule(
//            BusinessRuleException exception, WebRequest webRequest) {
//        log.warn("Business rule violation [{}]: {}", webRequest.getDescription(false), exception.getMessage());
//        return buildError(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage(), webRequest.getDescription(false));
//    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // 502 Bad Gateway
//    // ─────────────────────────────────────────────────────────────────────────
//
//    /** External payment gateway communication failure. */
//    @ExceptionHandler(PaymentException.class)
//    public ResponseEntity<ErrorResponseDto> handlePaymentException(
//            PaymentException exception, WebRequest webRequest) {
//        log.error("Payment gateway error [{}]: {}", webRequest.getDescription(false), exception.getMessage(), exception);
//        return buildError(HttpStatus.BAD_GATEWAY, exception.getMessage(), webRequest.getDescription(false));
//    }
//

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception, WebRequest webRequest) {
        log.warn("Max upload size exceeded [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.FILE_TOO_LARGE.getCode(),
                ErrorCodeEnum.FILE_TOO_LARGE.getDefaultMessage(),
                ErrorCodeEnum.FILE_TOO_LARGE.getStatus()
        );
    }

    @ExceptionHandler(InvalidFileException.class)
    public ResponseEntity<Object> handleInvalidFileException(
            InvalidFileException exception, WebRequest webRequest) {
        log.warn("Invalid file exception [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.FILE_INVALID_FORMAT.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.FILE_INVALID_FORMAT.getDefaultMessage(),
                ErrorCodeEnum.FILE_INVALID_FORMAT.getStatus()
        );
    }

    @ExceptionHandler(FileStorageException.class)
    public ResponseEntity<Object> handleFileStorageException(
            FileStorageException exception, WebRequest webRequest) {
        log.error("File storage exception [{}]: {}", webRequest.getDescription(false), exception.getMessage(), exception);
        return wrapWithResponse(
                ErrorCodeEnum.FILE_UPLOAD_FAILED.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.FILE_UPLOAD_FAILED.getDefaultMessage(),
                ErrorCodeEnum.FILE_UPLOAD_FAILED.getStatus()
        );
    }

    @ExceptionHandler(PasswordAlreadySetException.class)
    public ResponseEntity<Object> handlePasswordAlreadySetException(
            PasswordAlreadySetException exception, WebRequest webRequest) {
        log.warn("Password already set [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.PASSWORD_ALREADY_SET.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.PASSWORD_ALREADY_SET.getDefaultMessage(),
                ErrorCodeEnum.PASSWORD_ALREADY_SET.getStatus()
        );
    }

    @ExceptionHandler(PasswordNotSetException.class)
    public ResponseEntity<Object> handlePasswordNotSetException(
            PasswordNotSetException exception, WebRequest webRequest) {
        log.warn("Password not set [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.PASSWORD_NOT_SET.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.PASSWORD_NOT_SET.getDefaultMessage(),
                ErrorCodeEnum.PASSWORD_NOT_SET.getStatus()
        );
    }

    @ExceptionHandler(StaffProfileAlreadyExistsException.class)
    public ResponseEntity<Object> handleStaffProfileAlreadyExistsException(
            StaffProfileAlreadyExistsException exception, WebRequest webRequest) {
        log.warn("Staff profile already exists [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.STAFF_PROFILE_ALREADY_EXISTS.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.STAFF_PROFILE_ALREADY_EXISTS.getDefaultMessage(),
                ErrorCodeEnum.STAFF_PROFILE_ALREADY_EXISTS.getStatus()
        );
    }

    @ExceptionHandler(StaffIdAlreadyExistsException.class)
    public ResponseEntity<Object> handleStaffIdAlreadyExistsException(
            StaffIdAlreadyExistsException exception, WebRequest webRequest) {
        log.warn("Staff id already exists [{}]: {}", webRequest.getDescription(false), exception.getMessage());
        return wrapWithResponse(
                ErrorCodeEnum.STAFF_ID_ALREADY_EXISTS.getCode(),
                exception.getMessage() != null ? exception.getMessage() : ErrorCodeEnum.STAFF_ID_ALREADY_EXISTS.getDefaultMessage(),
                ErrorCodeEnum.STAFF_ID_ALREADY_EXISTS.getStatus()
        );
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrityViolation(
            org.springframework.dao.DataIntegrityViolationException exception, WebRequest webRequest) {
        String msg = exception.getMessage() != null ? exception.getMessage() : "";
        Throwable root = exception.getRootCause();
        if (root != null && root.getMessage() != null) {
            msg = msg + " " + root.getMessage();
        }

        if (msg.contains("uk_staff_profile_staff_id")) {
            log.warn("Duplicate staff_id constraint violation [{}]: {}", webRequest.getDescription(false), msg);
            return wrapWithResponse(
                    ErrorCodeEnum.STAFF_ID_ALREADY_EXISTS.getCode(),
                    ErrorCodeEnum.STAFF_ID_ALREADY_EXISTS.getDefaultMessage(),
                    HttpStatus.CONFLICT
            );
        } else if (msg.contains("uk_staff_profile_user_id")) {
            log.warn("Duplicate user_id staff profile constraint violation [{}]: {}", webRequest.getDescription(false), msg);
            return wrapWithResponse(
                    ErrorCodeEnum.STAFF_PROFILE_ALREADY_EXISTS.getCode(),
                    ErrorCodeEnum.STAFF_PROFILE_ALREADY_EXISTS.getDefaultMessage(),
                    HttpStatus.CONFLICT
            );
        } else if (msg.contains("uk_student_profile_student_id")) {
            log.warn("Duplicate student_id constraint violation [{}]: {}", webRequest.getDescription(false), msg);
            return wrapWithResponse(
                    ErrorCodeEnum.STUDENT_ID_DUPLICATE.getCode(),
                    ErrorCodeEnum.STUDENT_ID_DUPLICATE.getDefaultMessage(),
                    HttpStatus.CONFLICT
            );
        } else if (msg.contains("uk_student_profile_user_id")) {
            log.warn("Duplicate user_id student profile constraint violation [{}]: {}", webRequest.getDescription(false), msg);
            return wrapWithResponse(
                    ErrorCodeEnum.STUDENT_USER_ALREADY_LINKED.getCode(),
                    ErrorCodeEnum.STUDENT_USER_ALREADY_LINKED.getDefaultMessage(),
                    HttpStatus.CONFLICT
            );
        }

        log.warn("Data integrity violation [{}]: {}", webRequest.getDescription(false), msg);
        return wrapWithResponse(
                ErrorCodeEnum.DUPLICATE_RESOURCE.getCode(),
                ErrorCodeEnum.DUPLICATE_RESOURCE.getDefaultMessage(),
                HttpStatus.CONFLICT
        );
    }

    // 500 Internal Server Error — catch-all
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleException(
            Exception exception, WebRequest webRequest) {
        // Log the full stack trace so developers can diagnose unexpected failures.
        log.error("Unexpected error [{}]", webRequest.getDescription(false), exception);
        return wrapWithResponse(ErrorCodeEnum.INTERNAL_SERVER_ERROR.getCode(),
                ErrorCodeEnum.INTERNAL_SERVER_ERROR.getDefaultMessage(),
                ErrorCodeEnum.INTERNAL_SERVER_ERROR.getStatus());
    }

}
