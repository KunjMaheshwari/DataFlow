package com.dayflow.zero.common;

import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException ex) {
        ApiError body = ApiError.of(ex.getCode(), ex.getTitle(), ex.getStatus().value(), ex.getMessage());
        return ResponseEntity.status(ex.getStatus()).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(DomainValidationException.class)
    public ResponseEntity<ApiError> handleDomainValidation(DomainValidationException ex) {
        ApiError body = ex.getFieldErrors().isEmpty()
                ? ApiError.of(ex.getCode(), ex.getTitle(), HttpStatus.BAD_REQUEST.value(), ex.getMessage())
                : ApiError.withFieldErrors(
                        ex.getCode(),
                        ex.getTitle(),
                        HttpStatus.BAD_REQUEST.value(),
                        ex.getMessage(),
                        ex.getFieldErrors());
        return ResponseEntity.badRequest().contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleResourceNotFound(ResourceNotFoundException ex) {
        ApiError body = ApiError.of(ex.getCode(), ex.getTitle(), HttpStatus.NOT_FOUND.value(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(DomainConflictException.class)
    public ResponseEntity<ApiError> handleDomainConflict(DomainConflictException ex) {
        ApiError body = ApiError.of(ex.getCode(), ex.getTitle(), HttpStatus.CONFLICT.value(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        List<ApiError.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ApiError.FieldErrorDetail(
                        fe.getField(),
                        fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "Invalid value"))
                .toList();
        ApiError body = ApiError.withFieldErrors(
                "VALIDATION_ERROR",
                "Request validation failed",
                HttpStatus.BAD_REQUEST.value(),
                "One or more fields failed validation.",
                fields);
        return ResponseEntity.badRequest().contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex) {
        List<ApiError.FieldErrorDetail> fields = ex.getConstraintViolations().stream()
                .map(cv -> new ApiError.FieldErrorDetail(cv.getPropertyPath().toString(), cv.getMessage()))
                .toList();
        ApiError body = ApiError.withFieldErrors(
                "VALIDATION_ERROR",
                "Constraint validation failed",
                HttpStatus.BAD_REQUEST.value(),
                "One or more request parameters failed validation.",
                fields);
        return ResponseEntity.badRequest().contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiError> handleMalformedRequest(Exception ex) {
        ApiError body = ApiError.of(
                "VALIDATION_ERROR",
                "Malformed request",
                HttpStatus.BAD_REQUEST.value(),
                "The request payload or parameters could not be parsed.");
        return ResponseEntity.badRequest().contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiError> handleDuplicateKey(DuplicateKeyException ex) {
        ApiError body = ApiError.of(
                "CONFLICT",
                "Resource already exists",
                HttpStatus.CONFLICT.value(),
                "A record with the same unique key already exists.");
        return ResponseEntity.status(HttpStatus.CONFLICT).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleIntegrityViolation(DataIntegrityViolationException ex) {
        ApiError body = ApiError.of(
                "CONFLICT",
                "Database integrity constraint violated",
                HttpStatus.CONFLICT.value(),
                "The requested operation violates a relational integrity constraint.");
        return ResponseEntity.status(HttpStatus.CONFLICT).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(CannotAcquireLockException.class)
    public ResponseEntity<ApiError> handleDatabaseBusy(CannotAcquireLockException ex) {
        log.warn("SQLite lock contention encountered: {}", ex.getMessage());
        ApiError body = ApiError.of(
                "DATABASE_BUSY",
                "Local database temporarily busy",
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                "The local SQLite database is busy. Please retry momentarily.");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        ApiError body = ApiError.of(
                "PAYLOAD_TOO_LARGE",
                "Uploaded file exceeds maximum allowed size",
                HttpStatus.PAYLOAD_TOO_LARGE.value(),
                "The uploaded file exceeds the maximum permitted upload limit.");
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(NoResourceFoundException ex) {
        ApiError body = ApiError.of(
                "NOT_FOUND",
                "Endpoint not found",
                HttpStatus.NOT_FOUND.value(),
                "The requested resource does not exist.");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(PROBLEM_JSON).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex) {
        log.error("Unhandled backend exception", ex);
        ApiError body = ApiError.of(
                "INTERNAL_ERROR",
                "Internal server error",
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "An unexpected local backend error occurred.");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(PROBLEM_JSON).body(body);
    }
}
