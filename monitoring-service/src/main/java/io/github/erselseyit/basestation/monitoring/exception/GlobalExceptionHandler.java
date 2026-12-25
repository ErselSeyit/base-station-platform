package io.github.erselseyit.basestation.monitoring.exception;

import java.io.IOException;

import org.apache.catalina.connector.ClientAbortException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;

import io.github.erselseyit.basestation.common.exception.BaseGlobalExceptionHandler;
import io.github.erselseyit.basestation.common.exception.ErrorResponse;

/**
 * Global exception handler for monitoring service.
 *
 * <p>Extends the base exception handler from common module to provide
 * consistent error handling across all services in the platform.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseGlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Handles client abort exceptions (broken pipe).
     * This occurs when the client disconnects before the response is fully sent.
     * Logged at DEBUG level since this is usually benign (client timeout, navigation away, etc).
     */
    @ExceptionHandler(ClientAbortException.class)
    public void handleClientAbort(ClientAbortException ex) {
        log.debug("Client disconnected before response completed: {}", ex.getMessage());
        // No response needed - client is gone
    }

    /**
     * Handles a change that is based on an old version (409 Conflict).
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOldVersion(OptimisticLockingFailureException ex, WebRequest request) {
        String errorId = generateErrorId();
        log.warn("Change is based on an old version: {} [ErrorId: {}]", ex.getMessage(), errorId);

        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(new ErrorResponse(
                        "Conflict",
                        "Someone else changed this in the meantime. Load it again and repeat your change.",
                        errorId,
                        extractPath(request)));
    }

    /**
     * Handles IO exceptions that may wrap client disconnection errors.
     */
    @ExceptionHandler(IOException.class)
    public void handleIOException(IOException ex) {
        if (ex.getMessage() != null && ex.getMessage().contains("Broken pipe")) {
            log.debug("Client disconnected (broken pipe): {}", ex.getMessage());
        } else {
            log.warn("IO error during request processing: {}", ex.getMessage());
        }
        // No response needed for connection errors
    }
}
