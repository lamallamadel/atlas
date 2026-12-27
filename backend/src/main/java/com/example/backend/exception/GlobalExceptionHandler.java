package com.example.backend.exception;

import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final org.slf4j.Logger UNEXPECTED_LOG =
            org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String PROBLEM_JSON_MEDIA_TYPE = "application/problem+json";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {

        // Keep stable ordering + first message per field
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }

        // Tests expect detail to contain the single message when only 1 error exists
        String detail = "Validation failed";
        if (errors.size() == 1) {
            detail = errors.values().iterator().next();
        }

        ProblemDetail pd =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        detail,
                        request.getRequestURI());

        // Preserve your existing payload shape:
        // { ..., "properties": { "errors": { field: message } } }
        pd.addProperty("errors", errors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(pd);
    }

    /**
     * Covers Jackson deserialization errors (e.g. invalid enum value in JSON). Without this, it
     * falls into the generic handler and returns 500.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        ProblemDetail pd =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        "Invalid request body",
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(pd);
    }

    /** Fichier ou envoi au-delà des limites de Spring (10 Mo par fichier, 60 Mo par envoi). */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxUploadSize(
            org.springframework.web.multipart.MaxUploadSizeExceededException ex,
            HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "FILE_TOO_LARGE",
                        HttpStatus.PAYLOAD_TOO_LARGE.value(),
                        "Fichier trop volumineux : 10 Mo au plus par fichier, 60 Mo par envoi.",
                        request.getRequestURI());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleEntityNotFoundException(
            EntityNotFoundException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Not Found",
                        HttpStatus.NOT_FOUND.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleResourceNotFoundException(
            ResourceNotFoundException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Not Found",
                        HttpStatus.NOT_FOUND.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDeniedException(
            AccessDeniedException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Forbidden",
                        HttpStatus.FORBIDDEN.value(),
                        "Access is denied",
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthenticationException(
            AuthenticationException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Unauthorized",
                        HttpStatus.UNAUTHORIZED.value(),
                        "Authentication failed",
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleIllegalArgumentException(
            IllegalArgumentException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    public ResponseEntity<ProblemDetail> handleInvalidStatusTransitionException(
            InvalidStatusTransitionException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(WorkflowValidationException.class)
    public ResponseEntity<ProblemDetail> handleWorkflowValidationException(
            WorkflowValidationException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Workflow Validation Failed",
                        HttpStatus.BAD_REQUEST.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        if (ex.getValidationErrors() != null) {
            problemDetail.addProperty("validationErrors", ex.getValidationErrors());

            Map<String, Object> errors = ex.getValidationErrors();
            if (errors.containsKey("missingRequiredFields")) {
                problemDetail.addProperty("errorType", "MISSING_REQUIRED_FIELDS");
            } else if (errors.containsKey("roleAuthorizationError")) {
                problemDetail.addProperty("errorType", "ROLE_AUTHORIZATION_FAILED");
            } else if (errors.containsKey("preConditionError")) {
                problemDetail.addProperty("errorType", "PRE_CONDITION_NOT_MET");
            } else if (errors.containsKey("failedConditions")) {
                problemDetail.addProperty("errorType", "CUSTOM_CONDITION_FAILED");
            } else if (errors.containsKey("transition")) {
                problemDetail.addProperty("errorType", "INVALID_TRANSITION");
            }
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(TenantHeaderMissingException.class)
    public ResponseEntity<ProblemDetail> handleTenantHeaderMissingException(
            TenantHeaderMissingException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        "Missing organization context",
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(CrossTenantAccessException.class)
    public ResponseEntity<ProblemDetail> handleCrossTenantAccessException(
            CrossTenantAccessException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Not Found",
                        HttpStatus.NOT_FOUND.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(FileValidationException.class)
    public ResponseEntity<ProblemDetail> handleFileValidationException(
            FileValidationException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(UnauthorizedAccessException.class)
    public ResponseEntity<ProblemDetail> handleUnauthorizedAccessException(
            UnauthorizedAccessException ex, HttpServletRequest request) {
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Forbidden",
                        HttpStatus.FORBIDDEN.value(),
                        ex.getMessage(),
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        ProblemDetail pd =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        "Invalid parameter value",
                        request.getRequestURI());
        pd.addProperty("parameter", ex.getName());
        pd.addProperty("value", String.valueOf(ex.getValue()));

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(pd);
    }

    /**
     * Paramètre ou en-tête obligatoire absent ({@code @RequestParam}, {@code @RequestHeader}) :
     * erreur du client, pas du serveur (avant : 500 par le gestionnaire générique).
     */
    /** Adresse d'API inconnue : 404, pas une erreur du serveur (avant : 500 générique). */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(
            org.springframework.web.servlet.resource.NoResourceFoundException ex,
            HttpServletRequest request) {
        ProblemDetail pd =
                new ProblemDetail(
                        "about:blank",
                        "Not Found",
                        HttpStatus.NOT_FOUND.value(),
                        "Adresse inconnue : " + request.getRequestURI(),
                        request.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(pd);
    }

    @ExceptionHandler(org.springframework.web.bind.ServletRequestBindingException.class)
    public ResponseEntity<ProblemDetail> handleMissingParameter(
            org.springframework.web.bind.ServletRequestBindingException ex,
            HttpServletRequest request) {
        ProblemDetail pd =
                new ProblemDetail(
                        "about:blank",
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        ex.getMessage(),
                        request.getRequestURI());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(pd);
    }

    /**
     * Statut et message choisis par le service (409, 422…). Sans ce gestionnaire, ces exceptions
     * tombaient dans le gestionnaire générique et sortaient en 500.
     */
    /**
     * Cache partagé (Redis) injoignable : service momentanément indisponible, pas une erreur de
     * l'application (lot T4).
     */
    @ExceptionHandler(org.springframework.data.redis.RedisConnectionFailureException.class)
    public ResponseEntity<ProblemDetail> handleRedisUnavailable(
            org.springframework.data.redis.RedisConnectionFailureException ex,
            HttpServletRequest request) {
        UNEXPECTED_LOG.warn(
                "Redis injoignable sur {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Service Unavailable",
                        HttpStatus.SERVICE_UNAVAILABLE.value(),
                        "CACHE_UNAVAILABLE: le cache partagé est injoignable, réessayez plus tard.",
                        request.getRequestURI());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }

    /** Méthode HTTP que la route ne connaît pas : 405 avec les méthodes permises, pas un 500. */
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            org.springframework.web.HttpRequestMethodNotSupportedException ex,
            HttpServletRequest request) {
        return refusedByRoute(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Méthode " + ex.getMethod() + " non permise sur cette adresse.",
                ex.getHeaders(),
                request);
    }

    /** Corps envoyé dans un format que la route ne lit pas : 415, pas un 500. */
    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMediaTypeNotSupported(
            org.springframework.web.HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        return refusedByRoute(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Format du contenu non pris en charge.",
                ex.getHeaders(),
                request);
    }

    private static ResponseEntity<ProblemDetail> refusedByRoute(
            HttpStatus status,
            String detail,
            org.springframework.http.HttpHeaders headers,
            HttpServletRequest request) {
        return ResponseEntity.status(status)
                .headers(headers)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(
                        new ProblemDetail(
                                "about:blank",
                                status.getReasonPhrase(),
                                status.value(),
                                detail,
                                request.getRequestURI()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatusException(
            ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        ProblemDetail pd =
                new ProblemDetail(
                        "about:blank",
                        status != null ? status.getReasonPhrase() : "Error",
                        ex.getStatusCode().value(),
                        ex.getReason() != null ? ex.getReason() : "Request failed",
                        request.getRequestURI());
        return ResponseEntity.status(ex.getStatusCode())
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(pd);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleGenericException(
            Exception ex, HttpServletRequest request) {
        // Sans cette trace, un 500 ne laisse rien dans les journaux.
        UNEXPECTED_LOG.error(
                "Erreur inattendue sur {} {}", request.getMethod(), request.getRequestURI(), ex);
        ProblemDetail problemDetail =
                new ProblemDetail(
                        "about:blank",
                        "Internal Server Error",
                        HttpStatus.INTERNAL_SERVER_ERROR.value(),
                        "An unexpected error occurred",
                        request.getRequestURI());

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.parseMediaType(PROBLEM_JSON_MEDIA_TYPE))
                .body(problemDetail);
    }
}
