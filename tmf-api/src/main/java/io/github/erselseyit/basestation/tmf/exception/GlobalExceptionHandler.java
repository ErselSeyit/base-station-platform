package io.github.erselseyit.basestation.tmf.exception;

import org.springframework.web.bind.annotation.RestControllerAdvice;

import io.github.erselseyit.basestation.common.exception.BaseGlobalExceptionHandler;

/**
 * Global exception handler for the TMF API service.
 *
 * <p>Extends the base exception handler from common module to provide
 * consistent error handling across all services in the platform.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseGlobalExceptionHandler {
    // All common exception handling is inherited from BaseGlobalExceptionHandler
}
