package com.nobitech.jansignal.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;

import java.net.URI;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(software.amazon.awssdk.core.exception.SdkException.class)
    public ProblemDetail handleSdkException(
            software.amazon.awssdk.core.exception.SdkException ex,
            HttpServletRequest request) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Service temporarily unavailable. Please retry.");
        pd.setTitle("Service unavailable");
        pd.setType(java.net.URI.create("https://jansignal.nobitech.com/problems/503"));
        pd.setInstance(java.net.URI.create(request.getRequestURI()));
        pd.setProperty("code", "INFRASTRUCTURE_UNAVAILABLE");
        pd.setProperty("retryable", true);
        return pd;
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> forbidden(HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.FORBIDDEN, "Access denied",
                "You do not have permission to perform this operation.", request);
        detail.setProperty("code", "FORBIDDEN");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(detail);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.NOT_FOUND, "Resource not found", ex.getMessage(), request);
        detail.setProperty("code", "RESOURCE_NOT_FOUND");
        return detail;
    }

    @ExceptionHandler(BusinessConflictException.class)
    ProblemDetail conflict(BusinessConflictException ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.CONFLICT, "Request conflict", ex.getMessage(), request);
        detail.setProperty("code", "BUSINESS_CONFLICT");
        return detail;
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ProblemDetail> unsupportedMediaType(HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type",
                "Content-Type is not supported.", request);
        detail.setProperty("code", "UNSUPPORTED_MEDIA_TYPE");
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(detail);
    }

    @ExceptionHandler(DynamoDbException.class)
    ResponseEntity<ProblemDetail> dynamoDbUnavailable(DynamoDbException ex, HttpServletRequest request) {
        log.error("DynamoDB infrastructure failure for {} {}", request.getMethod(), request.getRequestURI(), ex);
        ProblemDetail detail = problem(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable",
                "Database service is temporarily unavailable.", request);
        detail.setProperty("code", "DATABASE_UNAVAILABLE");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(detail);
    }

    @ExceptionHandler({ MethodArgumentNotValidException.class, HandlerMethodValidationException.class,
            ConstraintViolationException.class, IllegalArgumentException.class })
    ResponseEntity<ProblemDetail> validation(Exception ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.BAD_REQUEST, "Validation failed",
                "One or more request values are invalid.", request);
        if (ex instanceof MethodArgumentNotValidException validation) {
            Map<String, String> errors = validation.getBindingResult().getFieldErrors().stream()
                    .collect(Collectors.toMap(FieldError::getField,
                            e -> e.getDefaultMessage() == null ? "Invalid value" : e.getDefaultMessage(), (a, b) -> a,
                            TreeMap::new));
            detail.setProperty("errors", errors);
        }
        return ResponseEntity.badRequest().body(detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> malformed(HttpServletRequest request) {
        return ResponseEntity.badRequest().body(
                problem(HttpStatus.BAD_REQUEST, "Malformed request", "Request body is missing or malformed.", request));
    }

    @ExceptionHandler({ MissingServletRequestParameterException.class, MissingRequestHeaderException.class })
    ResponseEntity<ProblemDetail> missingParameter(MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "Missing request parameter",
                "A required request parameter is missing.", request));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled request failure for {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity.internalServerError().body(problem(HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error", "An unexpected error occurred.", request));
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("https://jansignal.nobitech.com/problems/" + status.value()));
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }
}
