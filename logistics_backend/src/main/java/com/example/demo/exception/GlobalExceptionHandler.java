package com.example.demo.exception;

import com.example.demo.routing.RoutingServiceUnavailableException;
import com.example.demo.security.LoginProtectionService;
import com.example.demo.security.PasswordPolicyValidator;
import com.example.demo.security.RevocationStoreUnavailableException;
import com.example.demo.service.IdempotencyService;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.OptimisticLockException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationExceptions(MethodArgumentNotValidException ex,
                                                               WebRequest request) {
        List<FieldError> fieldErrors = ex.getBindingResult().getFieldErrors();
        List<ObjectError> globalErrors = ex.getBindingResult().getGlobalErrors();
        Map<String, String> errors = new LinkedHashMap<>();
        if (fieldErrors != null) {
            for (FieldError error : fieldErrors) {
                errors.put(error.getField(), error.getDefaultMessage());
            }
        }
        if (globalErrors != null) {
            for (ObjectError error : globalErrors) {
                errors.put(error.getObjectName(), error.getDefaultMessage());
            }
        }
        String detailedMessage = errors.isEmpty()
                ? "Validation failed"
                : String.join("; ", errors.values());
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                "Validation failed",
                errors,
                request.getDescription(false),
                "VALIDATION_FAILED",
                detailedMessage,
                null
        );
        return ResponseEntity.badRequest().body(apiError);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex,
                                                          WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                null,
                request.getDescription(false)
        );
        return ResponseEntity.badRequest().body(apiError);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex,
                                                   WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(apiError);
    }

    @ExceptionHandler(RoutingServiceUnavailableException.class)
    public ResponseEntity<ApiError> handleRoutingUnavailable(RoutingServiceUnavailableException ex,
                                                             WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                ex.getMessage(),
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(apiError);
    }

    @ExceptionHandler(RevocationStoreUnavailableException.class)
    public ResponseEntity<ApiError> handleRevocationStoreUnavailable(RevocationStoreUnavailableException ex,
                                                                     WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                "Authentication revocation service temporarily unavailable",
                null,
                request.getDescription(false),
                "REVOCATION_STORE_UNAVAILABLE",
                "Authentication revocation service temporarily unavailable",
                null
        );
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(apiError);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadablePayload(HttpMessageNotReadableException ex,
                                                            WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                "Malformed request payload or invalid enum value",
                null,
                request.getDescription(false)
        );
        return ResponseEntity.badRequest().body(apiError);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthenticationException(AuthenticationException ex,
                                                                  WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.UNAUTHORIZED.value(),
                "Invalid credentials or selected portal",
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(apiError);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex,
                                                       WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.FORBIDDEN.value(),
                "Access denied",
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(apiError);
    }

    @ExceptionHandler(PasswordPolicyValidator.PasswordPolicyException.class)
    public ResponseEntity<ApiError> handlePasswordPolicy(PasswordPolicyValidator.PasswordPolicyException ex,
                                                         WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                null,
                request.getDescription(false)
        );
        return ResponseEntity.badRequest().body(apiError);
    }

    @ExceptionHandler(LoginProtectionService.RateLimitExceededException.class)
    public ResponseEntity<ApiError> handleRateLimit(LoginProtectionService.RateLimitExceededException ex,
                                                      WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.TOO_MANY_REQUESTS.value(),
                ex.getMessage(),
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(apiError);
    }

    @ExceptionHandler(LoginProtectionService.AccountLockedException.class)
    public ResponseEntity<ApiError> handleAccountLocked(LoginProtectionService.AccountLockedException ex,
                                                          WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.LOCKED.value(),
                ex.getMessage(),
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.LOCKED)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(apiError);
    }

    @ExceptionHandler({
            StaleStateConflictException.class,
            ObjectOptimisticLockingFailureException.class,
            OptimisticLockingFailureException.class,
            OptimisticLockException.class,
            PessimisticLockingFailureException.class
    })
    public ResponseEntity<ApiError> handleConcurrencyConflict(Exception ex, WebRequest request) {
        Long currentVersion = ex instanceof StaleStateConflictException stale ? stale.getCurrentVersion() : null;
        String msg = "Resource was modified by another concurrent operation. Reload the latest state and retry.";
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                msg,
                null,
                request.getDescription(false),
                "CONCURRENT_MODIFICATION",
                msg,
                currentVersion
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(apiError);
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<ApiError> handleInsufficientStock(InsufficientStockException ex,
                                                            WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                null,
                request.getDescription(false),
                "INSUFFICIENT_STOCK",
                ex.getMessage(),
                null
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(apiError);
    }

    @ExceptionHandler(InvalidStateTransitionException.class)
    public ResponseEntity<ApiError> handleInvalidStateTransition(InvalidStateTransitionException ex,
                                                                 WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                null,
                request.getDescription(false),
                "INVALID_STATE_TRANSITION",
                ex.getMessage(),
                null
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(apiError);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataIntegrityViolation(DataIntegrityViolationException ex,
                                                                 WebRequest request) {
        Throwable root = ex.getMostSpecificCause();
        String raw = (root != null && root.getMessage() != null ? root.getMessage() : ex.getMessage());
        String lower = raw != null ? raw.toLowerCase(java.util.Locale.ROOT) : "";
        boolean isDuplicate = lower.contains("duplicate")
                || lower.contains("unique")
                || lower.contains("uq_")
                || lower.contains("23505");
        String code = isDuplicate ? "DUPLICATE_RESOURCE" : "DATA_INTEGRITY_VIOLATION";
        String msg = isDuplicate
                ? "A record with that unique code or identifier already exists."
                : "Operation rejected by database integrity or uniqueness constraints.";
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                msg,
                null,
                request.getDescription(false),
                code,
                msg,
                null
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(apiError);
    }

    @ExceptionHandler(IdempotencyService.IdempotencyInFlightException.class)
    public ResponseEntity<ApiError> handleIdempotencyInFlight(
            IdempotencyService.IdempotencyInFlightException ex,
            WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                null,
                request.getDescription(false),
                "IDEMPOTENCY_KEY_IN_FLIGHT",
                ex.getMessage(),
                null
        );
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(apiError);
    }

    @ExceptionHandler(IdempotencyService.IdempotencyConflictException.class)
    public ResponseEntity<ApiError> handleIdempotencyConflict(
            IdempotencyService.IdempotencyConflictException ex,
            WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.UNPROCESSABLE_ENTITY.value(),
                ex.getMessage(),
                null,
                request.getDescription(false),
                "IDEMPOTENCY_KEY_PAYLOAD_MISMATCH",
                ex.getMessage(),
                null
        );
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(apiError);
    }

    @ExceptionHandler(MasterDataValidationException.class)
    public ResponseEntity<Map<String, Object>> handleMasterDataValidation(
            MasterDataValidationException ex, WebRequest request) {
        Map<String, String> validationErrors = new LinkedHashMap<>();
        java.util.List<MasterDataValidationException.RowError> sanitizedRows = new java.util.ArrayList<>();
        for (MasterDataValidationException.RowError err : ex.getRowErrors()) {
            validationErrors.put("row_" + err.row() + "." + err.field(), err.message());
            String safeVal = err.rejectedValue() == null ? null
                    : err.rejectedValue().replaceAll("[\\r\\n\\t<>]", " ");
            if (safeVal != null && safeVal.length() > 64) {
                safeVal = safeVal.substring(0, 64) + "...";
            }
            sanitizedRows.add(new MasterDataValidationException.RowError(
                    err.row(), err.field(), safeVal, err.message()));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now());
        body.put("status", HttpStatus.UNPROCESSABLE_ENTITY.value());
        body.put("error", ex.getMessage());
        body.put("code", "MASTER_DATA_VALIDATION_FAILED");
        body.put("validationErrors", validationErrors);
        body.put("rowErrors", sanitizedRows);
        body.put("path", request.getDescription(false));
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResourceFound(NoResourceFoundException ex,
                                                          WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.NOT_FOUND.value(),
                "Resource not found",
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(apiError);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGlobal(Exception ex, WebRequest request) {
        ApiError apiError = new ApiError(
                Instant.now(),
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "An unexpected error occurred",
                null,
                request.getDescription(false)
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(apiError);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ApiError {
        private final Instant timestamp;
        private final int status;
        private final String error;
        private final Map<String, String> validationErrors;
        private final String path;
        private final String code;
        private final String message;
        private final Long currentVersion;

        public ApiError(Instant timestamp, int status, String error,
                        Map<String, String> validationErrors, String path) {
            this(timestamp, status, error, validationErrors, path, null, null, null);
        }

        public ApiError(Instant timestamp, int status, String error,
                        Map<String, String> validationErrors, String path,
                        String code, String message, Long currentVersion) {
            this.timestamp = timestamp;
            this.status = status;
            this.error = error;
            this.validationErrors = validationErrors;
            this.path = path;
            this.code = code;
            this.message = message;
            this.currentVersion = currentVersion;
        }

        public Instant getTimestamp() {
            return timestamp;
        }

        public int getStatus() {
            return status;
        }

        public String getError() {
            return error;
        }

        public Map<String, String> getValidationErrors() {
            return validationErrors;
        }

        public String getPath() {
            return path;
        }

        public String getCode() {
            return code;
        }

        public String getMessage() {
            return message;
        }

        public Long getCurrentVersion() {
            return currentVersion;
        }
    }
}
