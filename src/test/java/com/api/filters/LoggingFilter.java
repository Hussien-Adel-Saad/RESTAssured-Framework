package com.api.filters;

import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Logging filter for HTTP requests and responses with correlation ID support.
 * Provides structured logging for debugging and monitoring purposes.
 */
public class LoggingFilter implements Filter {

    private static final Logger httpLogger = LogManager.getLogger("HTTP_TRAFFIC");
    private static final Logger logger = LogManager.getLogger(LoggingFilter.class);

    private final boolean logRequestBody;
    private final boolean logResponseBody;
    private final boolean maskSensitiveData;

    public LoggingFilter() {
        this.logRequestBody = Boolean.parseBoolean(System.getProperty("logging.include.request.body", "false"));
        this.logResponseBody = Boolean.parseBoolean(System.getProperty("logging.include.response.body", "false"));
        this.maskSensitiveData = Boolean.parseBoolean(System.getProperty("logging.mask.sensitive.data", "true"));
    }

    @Override
    public Response filter(FilterableRequestSpecification requestSpec,
                           FilterableResponseSpecification responseSpec,
                           FilterContext ctx) {

        // Generate correlation ID for this request
        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        ThreadContext.put("correlationId", correlationId);

        // Log request details
        Instant startTime = Instant.now();
        logRequest(requestSpec, correlationId);

        try {
            // Execute the request
            Response response = ctx.next(requestSpec, responseSpec);

            // Calculate response time
            Instant endTime = Instant.now();
            long responseTimeMs = Duration.between(startTime, endTime).toMillis();

            // Log response details
            logResponse(response, correlationId, responseTimeMs);

            return response;

        } catch (Exception e) {
            // Log error details
            long responseTimeMs = Duration.between(startTime, Instant.now()).toMillis();
            logError(requestSpec, correlationId, responseTimeMs, e);
            throw e;

        } finally {
            // Clean up correlation ID from thread context
            ThreadContext.remove("correlationId");
        }
    }

    private void logRequest(FilterableRequestSpecification requestSpec, String correlationId) {
        try {
            StringBuilder logMessage = new StringBuilder();
            logMessage.append("HTTP REQUEST [").append(correlationId).append("] ");
            logMessage.append(requestSpec.getMethod()).append(" ");
            logMessage.append(requestSpec.getURI());

            // Log headers (mask sensitive ones)
            if (!requestSpec.getHeaders().asList().isEmpty()) {
                logMessage.append("\nHeaders: ");
                requestSpec.getHeaders().asList().forEach(header -> {
                    String headerValue = maskSensitiveData && isSensitiveHeader(header.getName())
                            ? "****" : header.getValue();
                    logMessage.append("\n  ").append(header.getName()).append(": ").append(headerValue);
                });
            }

            // Log query parameters
            if (!requestSpec.getQueryParams().isEmpty()) {
                logMessage.append("\nQuery Params: ").append(requestSpec.getQueryParams());
            }

            // Log path parameters
            if (!requestSpec.getPathParams().isEmpty()) {
                logMessage.append("\nPath Params: ").append(requestSpec.getPathParams());
            }

            // Log request body if enabled
            if (logRequestBody && requestSpec.getBody() != null) {
                logMessage.append("\nRequest Body: ").append((String) requestSpec.getBody());
            }

            httpLogger.info(logMessage.toString());

        } catch (Exception e) {
            logger.warn("Failed to log request details: {}", e.getMessage());
        }
    }

    private void logResponse(Response response, String correlationId, long responseTimeMs) {
        try {
            StringBuilder logMessage = new StringBuilder();
            logMessage.append("HTTP RESPONSE [").append(correlationId).append("] ");
            logMessage.append("Status: ").append(response.getStatusCode());
            logMessage.append(" | Time: ").append(responseTimeMs).append("ms");

            // Log response headers
            if (!response.getHeaders().asList().isEmpty()) {
                logMessage.append("\nResponse Headers: ");
                response.getHeaders().asList().forEach(header ->
                        logMessage.append("\n  ").append(header.getName()).append(": ").append(header.getValue())
                );
            }

            // Log response body if enabled and not too large
            if (logResponseBody && response.getBody() != null) {
                String responseBody = response.getBody().asString();
                if (responseBody.length() > 1000) {
                    logMessage.append("\nResponse Body: ").append(responseBody.substring(0, 1000)).append("...[truncated]");
                } else {
                    logMessage.append("\nResponse Body: ").append(responseBody);
                }
            }

            httpLogger.info(logMessage.toString());

        } catch (Exception e) {
            logger.warn("Failed to log response details: {}", e.getMessage());
        }
    }

    private void logError(FilterableRequestSpecification requestSpec, String correlationId,
                          long responseTimeMs, Exception error) {
        try {
            StringBuilder logMessage = new StringBuilder();
            logMessage.append("HTTP ERROR [").append(correlationId).append("] ");
            logMessage.append(requestSpec.getMethod()).append(" ");
            logMessage.append(requestSpec.getURI());
            logMessage.append(" | Time: ").append(responseTimeMs).append("ms");
            logMessage.append(" | Error: ").append(error.getClass().getSimpleName());
            logMessage.append(" | Message: ").append(error.getMessage());

            httpLogger.error(logMessage.toString());

        } catch (Exception e) {
            logger.warn("Failed to log error details: {}", e.getMessage());
        }
    }

    private boolean isSensitiveHeader(String headerName) {
        String lowerHeaderName = headerName.toLowerCase();
        return lowerHeaderName.contains("authorization") ||
               lowerHeaderName.contains("password") ||
               lowerHeaderName.contains("token") ||
               lowerHeaderName.contains("secret") ||
               lowerHeaderName.contains("key");
    }
}