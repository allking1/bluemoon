package com.project.bluemoon.shared.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Dữ liệu yêu cầu không hợp lệ");
        problem.setTitle("Validation Failed");
        problem.setProperty("code", "VALIDATION_FAILED");
        problem.setProperty("errorCode", "VALIDATION_FAILED");
        problem.setProperty("timestamp", Instant.now());

        Map<String, String> errors = new HashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.put(fe.getField(), fe.getDefaultMessage());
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
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Tham số yêu cầu không đúng kiểu dữ liệu");
        problem.setTitle("Bad Request");
        problem.setProperty("code", "TYPE_MISMATCH");
        problem.setProperty("errorCode", "TYPE_MISMATCH");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleResourceNotFound(ResourceNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Not Found");
        problem.setProperty("code", "NOT_FOUND");
        problem.setProperty("errorCode", "NOT_FOUND");
        problem.setProperty("timestamp", Instant.now());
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
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLockingFailure(ObjectOptimisticLockingFailureException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Dữ liệu đã bị thay đổi bởi thao tác khác. Vui lòng tải lại và thử lại");
        problem.setTitle("Conflict");
        problem.setProperty("code", ConflictCodes.CONCURRENCY_CONFLICT);
        problem.setProperty("errorCode", ConflictCodes.CONCURRENCY_CONFLICT);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Dữ liệu bị trùng lặp hoặc vi phạm ràng buộc toàn vẹn dữ liệu");
        problem.setTitle("Conflict");
        problem.setProperty("code", ConflictCodes.DUPLICATE_RESOURCE);
        problem.setProperty("errorCode", ConflictCodes.DUPLICATE_RESOURCE);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusinessException(BusinessException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Violation");
        problem.setProperty("code", ex.getCode());
        problem.setProperty("errorCode", ex.getCode());
        problem.setProperty("timestamp", Instant.now());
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
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(LockedException.class)
    public ProblemDetail handleLockedException(LockedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần");
        problem.setTitle("Account Locked");
        problem.setProperty("code", "UNAUTHORIZED");
        problem.setProperty("errorCode", "UNAUTHORIZED");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(DisabledException.class)
    public ProblemDetail handleDisabledException(DisabledException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "Tài khoản đã bị vô hiệu hóa hoặc chưa kích hoạt");
        problem.setTitle("Account Disabled");
        problem.setProperty("code", "FORBIDDEN");
        problem.setProperty("errorCode", "FORBIDDEN");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthenticationException(AuthenticationException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, ex.getMessage() != null ? ex.getMessage() : "Yêu cầu xác thực không hợp lệ");
        problem.setTitle("Authentication Failed");
        problem.setProperty("code", "UNAUTHORIZED");
        problem.setProperty("errorCode", "UNAUTHORIZED");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
        problem.setTitle("Access Denied");
        problem.setProperty("code", "FORBIDDEN");
        problem.setProperty("errorCode", "FORBIDDEN");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneralException(Exception ex) {
        log.error("Unhandled exception: ", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau");
        problem.setTitle("Internal Server Error");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}
