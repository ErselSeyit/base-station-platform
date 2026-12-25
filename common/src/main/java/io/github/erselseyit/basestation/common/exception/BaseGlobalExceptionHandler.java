package io.github.erselseyit.basestation.common.exception;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import io.github.erselseyit.basestation.common.util.RequestUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

/**
 * Base exception handler providing consistent error handling across all services.
 *
 * <p>Microservices should extend this class and add @RestControllerAdvice annotation.
 * This ensures consistent error response format and handling patterns platform-wide.
 *
 * <p>Features:
 * - Unique error ID generation for tracking
 * - Proper HTTP status codes: a mistake in the request gets a 4xx from Spring's
 *   own {@link ResponseEntityExceptionHandler}, only a mistake of ours gets a 500
 * - No internal details exposed to clients
 * - Structured logging with error IDs
 * - Validation error handling
 *
 * <p>Example usage:
 * <pre>
 * {@code @RestControllerAdvice}
 * public class ServiceExceptionHandler extends BaseGlobalExceptionHandler {
 *     // Add service-specific exception handlers here
 * }
 * </pre>
 */
public abstract class BaseGlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(BaseGlobalExceptionHandler.class);

    /**
     * Handles IllegalArgumentException (400 Bad Request).
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(
            IllegalArgumentException e,
            WebRequest request) {
        String errorId = generateErrorId();
        log.warn("Illegal argument: {} [ErrorId: {}]", e.getMessage(), errorId);

        return ResponseEntity
                .badRequest()
                .body(new ErrorResponse(
                        "Invalid request",
                        e.getMessage(),
                        errorId,
                        extractPath(request)));
    }

    /**
     * Handles every mistake in a request that Spring recognises: a wrong or missing
     * value, unreadable JSON, an unknown path, the wrong method or content type.
     * Spring chooses the status and the explanation, the answer has our format.
     */
    @Override
    @Nullable
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e,
            @Nullable Object body,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        ResponseEntity<Object> answer = super.handleExceptionInternal(e, body, headers, status, request);
        if (answer == null) {
            return null; // the response is already on its way
        }

        String errorId = generateErrorId();
        if (status.is5xxServerError()) {
            log.error("Unexpected error [ErrorId: {}]", errorId, e);
        } else {
            log.warn("Request refused with {}: {} [ErrorId: {}]", status, e.getMessage(), errorId);
        }

        HttpStatus known = HttpStatus.resolve(status.value());
        String explanation = answer.getBody() instanceof ProblemDetail problem ? problem.getDetail() : null;
        return new ResponseEntity<>(
                new ErrorResponse(
                        known != null ? known.getReasonPhrase() : "Request failed",
                        explanation,
                        errorId,
                        extractPath(request)),
                answer.getHeaders(),
                status);
    }

    /**
     * Handles a role that is not enough for a method (403 Forbidden).
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException e,
            WebRequest request) {
        String errorId = generateErrorId();
        log.warn("Access denied: {} [ErrorId: {}]", e.getMessage(), errorId);

        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(
                        "Access denied",
                        "Your role does not allow this request",
                        errorId,
                        extractPath(request)));
    }

    /**
     * Handles validation failures in a request body (400 Bad Request).
     */
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException e,
            WebRequest request) {
        return validationFailed(e.getBindingResult()
                .getFieldErrors()
                .stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        error -> orInvalidValue(error.getDefaultMessage()),
                        BaseGlobalExceptionHandler::join)), request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return withAnyBody(handleValidation(e, request));
    }

    /**
     * Handles validation failures of single parameters (400 Bad Request).
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException e,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return withAnyBody(validationFailed(e.getParameterValidationResults()
                .stream()
                .collect(Collectors.toMap(
                        result -> String.valueOf(result.getMethodParameter().getParameterName()),
                        result -> result.getResolvableErrors().stream()
                                .map(error -> orInvalidValue(error.getDefaultMessage()))
                                .collect(Collectors.joining("; ")),
                        BaseGlobalExceptionHandler::join)), request));
    }

    /**
     * Handles validation failures of single parameters in classes that are
     * marked with {@code @Validated} (400 Bad Request).
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(
            ConstraintViolationException e,
            WebRequest request) {
        return validationFailed(e.getConstraintViolations()
                .stream()
                .collect(Collectors.toMap(
                        violation -> lastPart(violation.getPropertyPath()),
                        violation -> orInvalidValue(violation.getMessage()),
                        BaseGlobalExceptionHandler::join)), request);
    }

    private ResponseEntity<ErrorResponse> validationFailed(Map<String, String> errors, WebRequest request) {
        String errorId = generateErrorId();
        log.warn("Validation failed: {} [ErrorId: {}]", errors, errorId);

        return ResponseEntity
                .badRequest()
                .body(new ErrorResponse(
                        "Validation failed",
                        errors.toString(),
                        errorId,
                        extractPath(request)));
    }

    /**
     * Handles all unhandled exceptions (500 Internal Server Error).
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(
            Exception e,
            WebRequest request) {
        String errorId = generateErrorId();
        log.error("Unexpected error [ErrorId: {}]", errorId, e);

        // Don't expose internal error details to client
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(
                        "An unexpected error occurred",
                        "Please contact support with error ID: " + errorId,
                        errorId,
                        extractPath(request)));
    }

    /**
     * Generates a unique 8-character error ID for tracking.
     */
    protected String generateErrorId() {
        return UUID.randomUUID().toString().substring(0, RequestUtils.REQUEST_ID_LENGTH);
    }

    /**
     * Extracts the request path from WebRequest.
     */
    protected String extractPath(WebRequest request) {
        return request.getDescription(false).replace("uri=", "");
    }

    private static String orInvalidValue(@Nullable String message) {
        return message != null ? message : "Invalid value";
    }

    private static String join(String first, String second) {
        return first + "; " + second;
    }

    /** The parameter alone, without the name of the Java method in front of it. */
    private static String lastPart(Path path) {
        String last = "";
        for (Path.Node node : path) {
            last = String.valueOf(node.getName());
        }
        return last;
    }

    private static ResponseEntity<Object> withAnyBody(ResponseEntity<ErrorResponse> answer) {
        return new ResponseEntity<>(answer.getBody(), answer.getStatusCode());
    }
}
