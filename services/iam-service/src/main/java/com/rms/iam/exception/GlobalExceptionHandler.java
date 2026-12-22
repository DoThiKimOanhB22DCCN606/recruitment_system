package com.rms.iam.exception;

import com.rms.common.exception.RmsException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletRequest;
import com.rms.common.dto.ApiError;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RmsException.class)
    public ResponseEntity<ApiError> handleRmsException(RmsException ex, HttpServletRequest request) {
        String traceId = request.getHeader("X-Correlation-Id");
        if (traceId == null) {
            traceId = request.getHeader("traceId");
        }

        HttpStatus status = switch (ex.getErrorCode()) {
            case ERR_MISSING_CREDENTIALS, ERR_TOKEN_EXPIRED, ERR_INVALID_TOKEN -> HttpStatus.UNAUTHORIZED;
            case ERR_ACCOUNT_LOCKED, ERR_INSUFFICIENT_PERMISSION, ERR_TENANT_MISMATCH -> HttpStatus.FORBIDDEN;
            case ERR_EMAIL_ALREADY_EXISTS -> HttpStatus.CONFLICT;
            case ERR_VALIDATION_FAILED -> HttpStatus.BAD_REQUEST;
            case ERR_RESOURCE_NOT_FOUND -> HttpStatus.NOT_FOUND;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };

        ApiError apiError = new ApiError(ex.getErrorCode().name(), ex.getMessage(), null, traceId);
        return new ResponseEntity<>(apiError, status);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationExceptions(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String traceId = request.getHeader("X-Correlation-Id");
        if (traceId == null) {
            traceId = request.getHeader("traceId");
        }
        
        List<ApiError.Detail> details = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> new ApiError.Detail(error.getField(), error.getDefaultMessage()))
                .collect(Collectors.toList());
                
        ApiError apiError = new ApiError("ERR_VALIDATION_FAILED", "Validation failed", details, traceId);
        return new ResponseEntity<>(apiError, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgumentException(IllegalArgumentException ex, HttpServletRequest request) {
        String traceId = request.getHeader("X-Correlation-Id");
        if (traceId == null) {
            traceId = request.getHeader("traceId");
        }
        ApiError apiError = new ApiError("ERR_VALIDATION_FAILED", ex.getMessage(), null, traceId);
        return new ResponseEntity<>(apiError, HttpStatus.BAD_REQUEST);
    }

    // Keep the status of ResponseStatusException (e.g. 404 from internal lookups) so callers can
    // tell "not found" apart from a server failure instead of receiving a blanket 500.
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<ApiError> handleResponseStatusException(
            org.springframework.web.server.ResponseStatusException ex, HttpServletRequest request) {
        String traceId = request.getHeader("X-Correlation-Id");
        if (traceId == null) {
            traceId = request.getHeader("traceId");
        }
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        String code = status == HttpStatus.NOT_FOUND ? "ERR_RESOURCE_NOT_FOUND" : "ERR_" + ex.getStatusCode().value();
        ApiError apiError = new ApiError(code, ex.getReason(), null, traceId);
        return new ResponseEntity<>(apiError, ex.getStatusCode());
    }

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleAllOtherExceptions(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception processing request: ", ex);
        String traceId = request.getHeader("X-Correlation-Id");
        if (traceId == null) {
            traceId = request.getHeader("traceId");
        }
        
        ApiError apiError = new ApiError("ERR_INTERNAL_SERVER_ERROR", ex.getMessage() != null ? ex.getMessage() : "An unexpected error occurred", null, traceId);
        return new ResponseEntity<>(apiError, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
