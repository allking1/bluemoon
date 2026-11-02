package com.project.bluemoon.property.controller;

import com.project.bluemoon.property.service.PropertyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackages = "com.project.bluemoon.property.controller")
public class PropertyExceptionHandler {

    @ExceptionHandler(PropertyException.class)
    public ResponseEntity<ProblemDetail> handle(PropertyException ex) {
        HttpStatus status = switch (ex.code()) {
            case "UNIT_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "INVALID_PAGE", "UNIT_CODE_INVALID" -> HttpStatus.BAD_REQUEST;
            case "UNIT_CODE_ALREADY_EXISTS", "UNIT_CONSTRAINT",
                    "UNIT_NOT_DRAFT", "UNIT_CANNOT_ACTIVATE" -> HttpStatus.CONFLICT;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
        String code = status == HttpStatus.INTERNAL_SERVER_ERROR
                ? "INTERNAL_ERROR" : ex.code();
        String detail = status == HttpStatus.INTERNAL_SERVER_ERROR
                ? "Unexpected property error" : ex.getMessage();
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setProperty("code", code);
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException ex) {
        return badRequest("VALIDATION_ERROR", "Request body is invalid");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleJson(
            HttpMessageNotReadableException ex) {
        return badRequest("INVALID_JSON", "Request body is not valid JSON");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleParameter(
            MethodArgumentTypeMismatchException ex) {
        return badRequest("INVALID_PARAMETER", "Request parameter has the wrong type");
    }

    private ResponseEntity<ProblemDetail> badRequest(String code, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        body.setProperty("code", code);
        return ResponseEntity.badRequest().body(body);
    }
}