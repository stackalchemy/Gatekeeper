package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.ApiErrorResponse;
import Gatekeeper.API_management_Service.Exception.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ApiErrorResponse> notFound(ResourceNotFoundException ex, HttpServletRequest request) { return error(HttpStatus.NOT_FOUND, ex.getMessage(), request, Map.of()); }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiErrorResponse> unauthenticated(AuthenticationException ex, HttpServletRequest request) { return error(HttpStatus.UNAUTHORIZED, "Invalid credentials", request, Map.of()); }

    @ExceptionHandler(SecurityException.class)
    ResponseEntity<ApiErrorResponse> forbidden(SecurityException ex, HttpServletRequest request) { return error(HttpStatus.FORBIDDEN, "Access is denied", request, Map.of()); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> invalidRequest(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> fields = new TreeMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ex.getBindingResult().getGlobalErrors().forEach(error -> fields.putIfAbsent("request", error.getDefaultMessage()));
        return error(HttpStatus.BAD_REQUEST, "Request validation failed", request, fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiErrorResponse> constraint(ConstraintViolationException ex, HttpServletRequest request) { return error(HttpStatus.BAD_REQUEST, "Request validation failed", request, Map.of()); }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiErrorResponse> badRequest(IllegalArgumentException ex, HttpServletRequest request) { return error(HttpStatus.BAD_REQUEST, ex.getMessage(), request, Map.of()); }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<ApiErrorResponse> conflict(IllegalStateException ex, HttpServletRequest request) { return error(HttpStatus.CONFLICT, ex.getMessage(), request, Map.of()); }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiErrorResponse> persistenceConflict(DataIntegrityViolationException ex, HttpServletRequest request) { return error(HttpStatus.CONFLICT, "The request conflicts with existing data", request, Map.of()); }

    private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String message, HttpServletRequest request, Map<String, String> fields) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, request.getRequestURI(), fields));
    }
}
