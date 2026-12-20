package com.project.bluemoon.shared.exception;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock clock;

    public GlobalExceptionHandler() {
        this(Clock.systemUTC());
    }

    @Autowired
    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private Instant now() {
        return Instant.now(clock);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Dữ liệu yêu cầu không hợp lệ");
        problem.setTitle("Validation Failed");
        problem.setProperty("code", "VALIDATION_FAILED");
        problem.setProperty("errorCode", "VALIDATION_FAILED");
        problem.setProperty("timestamp", now());

        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Định dạng dữ liệu yêu cầu không hợp lệ");
        problem.setTitle("Bad Request");
        problem.setProperty("code", "INVALID_REQUEST_BODY");
        problem.setProperty("errorCode", "INVALID_REQUEST_BODY");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Tham số yêu cầu không đúng kiểu dữ liệu");
        problem.setTitle("Bad Request");
        problem.setProperty("code", "TYPE_MISMATCH");
        problem.setProperty("errorCode", "TYPE_MISMATCH");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingRequestParameter(MissingServletRequestParameterException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Thiếu tham số yêu cầu bắt buộc: " + ex.getParameterName());
        problem.setTitle("Bad Request");
        problem.setProperty("code", "MISSING_REQUEST_PARAMETER");
        problem.setProperty("errorCode", "MISSING_REQUEST_PARAMETER");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ProblemDetail handleMissingRequestHeader(MissingRequestHeaderException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Thiếu header yêu cầu bắt buộc: " + ex.getHeaderName());
        problem.setTitle("Bad Request");
        problem.setProperty("code", "MISSING_REQUEST_HEADER");
        problem.setProperty("errorCode", "MISSING_REQUEST_HEADER");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNoResourceFound(NoResourceFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên yêu cầu");
        problem.setTitle("Not Found");
        problem.setProperty("code", "NOT_FOUND");
        problem.setProperty("errorCode", "NOT_FOUND");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.METHOD_NOT_ALLOWED, "Phương thức HTTP không được hỗ trợ cho đường dẫn này");
        problem.setTitle("Method Not Allowed");
        problem.setProperty("code", "METHOD_NOT_ALLOWED");
        problem.setProperty("errorCode", "METHOD_NOT_ALLOWED");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleResourceNotFound(ResourceNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Not Found");
        problem.setProperty("code", "NOT_FOUND");
        problem.setProperty("errorCode", "NOT_FOUND");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(ConflictException.class)
    public ProblemDetail handleConflict(ConflictException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Conflict");
        String specificCode = ex.getCode() != null ? ex.getCode() : "CONFLICT";
        String groupCode = resolveConflictGroupCode(specificCode);
        problem.setProperty("code", groupCode);
        problem.setProperty("errorCode", specificCode);
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLockingFailure(ObjectOptimisticLockingFailureException ex) {
        log.warn("Optimistic locking conflict: {}", ex.getMessage(), ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Dữ liệu đã bị thay đổi bởi thao tác khác. Vui lòng tải lại và thử lại");
        problem.setTitle("Conflict");
        problem.setProperty("code", ConflictCodes.CONCURRENCY_CONFLICT);
        problem.setProperty("errorCode", ConflictCodes.CONCURRENCY_CONFLICT);
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage(), ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Dữ liệu bị trùng lặp hoặc vi phạm ràng buộc toàn vẹn dữ liệu");
        problem.setTitle("Conflict");
        problem.setProperty("code", ConflictCodes.DUPLICATE_RESOURCE);
        problem.setProperty("errorCode", ConflictCodes.DUPLICATE_RESOURCE);
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(violation ->
                errors.putIfAbsent(violation.getPropertyPath().toString(), violation.getMessage()));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Dữ liệu yêu cầu không hợp lệ");
        problem.setTitle("Validation Failed");
        problem.setProperty("code", "VALIDATION_FAILED");
        problem.setProperty("errorCode", "VALIDATION_FAILED");
        problem.setProperty("errors", errors);
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ProblemDetail handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Dữ liệu yêu cầu không hợp lệ");
        problem.setTitle("Validation Failed");
        problem.setProperty("code", "VALIDATION_FAILED");
        problem.setProperty("errorCode", "VALIDATION_FAILED");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusinessException(BusinessException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Violation");
        problem.setProperty("code", ex.getCode());
        problem.setProperty("errorCode", ex.getCode());
        problem.setProperty("timestamp", now());
        return problem;
    }

    private String resolveConflictGroupCode(String specificCode) {
        if (specificCode == null) {
            return "CONFLICT";
        }
        if (ConflictCodes.DUPLICATE_RESOURCE.equals(specificCode)
                || ConflictCodes.INVALID_STATE.equals(specificCode)
                || ConflictCodes.CONCURRENCY_CONFLICT.equals(specificCode)) {
            return specificCode;
        }
        if (specificCode.endsWith("_EXISTS")
                || specificCode.endsWith("_ALREADY_EXISTS")
                || specificCode.endsWith("_OVERLAP")
                || specificCode.contains("DUPLICATE")
                || specificCode.contains("ALREADY_LINKED")) {
            return ConflictCodes.DUPLICATE_RESOURCE;
        }
        if (specificCode.contains("VERSION")
                || specificCode.contains("CONCURRENCY")
                || specificCode.contains("OPTIMISTIC")) {
            return ConflictCodes.CONCURRENCY_CONFLICT;
        }
        if (specificCode.contains("STATE")
                || specificCode.contains("STATUS")
                || specificCode.contains("ACTIVE")
                || specificCode.contains("ELIGIBLE")
                || specificCode.contains("CLOSED")
                || specificCode.contains("ENDED")
                || specificCode.contains("TRANSITION")
                || specificCode.contains("LOCKED")) {
            return ConflictCodes.INVALID_STATE;
        }
        return specificCode;
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail handleBadCredentials(BadCredentialsException ex) {
        String detail = (ex.getMessage() != null && !ex.getMessage().isBlank())
                ? ex.getMessage()
                : "Tên đăng nhập hoặc mật khẩu không chính xác";
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, detail);
        problem.setTitle("Unauthorized");
        problem.setProperty("code", "UNAUTHORIZED");
        problem.setProperty("errorCode", "UNAUTHORIZED");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(LockedException.class)
    public ProblemDetail handleLockedException(LockedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần");
        problem.setTitle("Account Locked");
        problem.setProperty("code", "UNAUTHORIZED");
        problem.setProperty("errorCode", "UNAUTHORIZED");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(DisabledException.class)
    public ProblemDetail handleDisabledException(DisabledException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "Tài khoản đã bị vô hiệu hóa hoặc chưa kích hoạt");
        problem.setTitle("Account Disabled");
        problem.setProperty("code", "FORBIDDEN");
        problem.setProperty("errorCode", "FORBIDDEN");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthenticationException(AuthenticationException ex) {
        log.debug("Authentication failed: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực không hợp lệ");
        problem.setTitle("Authentication Failed");
        problem.setProperty("code", "UNAUTHORIZED");
        problem.setProperty("errorCode", "UNAUTHORIZED");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
        problem.setTitle("Access Denied");
        problem.setProperty("code", "FORBIDDEN");
        problem.setProperty("errorCode", "FORBIDDEN");
        problem.setProperty("timestamp", now());
        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneralException(Exception ex) {
        log.error("Unhandled exception: ", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau");
        problem.setTitle("Internal Server Error");
        problem.setProperty("code", "INTERNAL_SERVER_ERROR");
        problem.setProperty("errorCode", "INTERNAL_SERVER_ERROR");
        problem.setProperty("timestamp", now());
        return problem;
    }
}
