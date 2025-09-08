package com.api.base;

import io.restassured.response.Response;
import com.api.utils.ConfigManager;
import com.api.utils.RetryManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.function.Supplier;

/**
 * BaseService (enhanced API handling, thread-safe, retryable)
 */
public abstract class BaseService {
    protected static final Logger logger = LogManager.getLogger(BaseService.class);

    protected final ConfigManager configManager;
    protected final AuthenticationManager authManager;
    protected final RetryManager retryManager;

    protected BaseService() {
        this.configManager = ConfigManager.getInstance();
        this.authManager = AuthenticationManager.getInstance();
        this.retryManager = RetryManager.getInstance();
        initializeService();
    }

    private void initializeService() {
        setupBaseConfiguration();
        configureAuthentication();
        performHealthCheck();
    }

    // Abstract methods that subclasses must implement
    protected abstract String getBasePath();
    protected abstract Map<String, String> getDefaultHeaders();
    protected abstract AuthenticationManager.AuthStrategy getAuthStrategy();

    // Optional override methods with default implementations
    protected String getBaseUri() {
        return configManager.getProperty("api.base.url");
    }

    protected int getTimeout() {
        return configManager.getIntProperty("api.timeout", 30000);
    }

    protected boolean isRetryEnabled() {
        return configManager.getBooleanProperty("retry.enabled", true);
    }

    protected String getHealthCheckEndpoint() {
        return null; // Default no health check
    }

    private void setupBaseConfiguration() {
        logger.info("Initializing service: BaseURI={}, BasePath={}", getBaseUri(), getBasePath());
    }

    private void configureAuthentication() {
        AuthenticationManager.AuthStrategy authStrategy = getAuthStrategy();
        if (authStrategy != null) {
            authManager.configureAuth(authStrategy);
            logger.info("Authentication configured: {}", authStrategy.getAuthType());
        }
    }

    private void performHealthCheck() {
        String healthEndpoint = getHealthCheckEndpoint();
        if (healthEndpoint != null &&
                configManager.getBooleanProperty("health.check.enabled", true)) {
            try {
                Response response = executeGet(healthEndpoint);
                if (response.getStatusCode() >= 400) {
                    logger.warn("Health check failed for service: {}", getClass().getSimpleName());
                } else {
                    logger.info("Health check passed for service: {}", getClass().getSimpleName());
                }
            } catch (Exception e) {
                logger.warn("Health check skipped: {}", e.getMessage());
            }
        }
    }

    // ===== SIMPLIFIED HTTP METHODS =====

    protected Response executeGet(String endpoint) {
        return executeWithRetryAndAuth(() ->
                RequestSpecFactory.getRequestSpec()
                        .basePath(getBasePath())
                        .headers(getDefaultHeaders())
                        .get(endpoint)
        );
    }

    protected Response executePost(String endpoint, Object payload) {
        return executeWithRetryAndAuth(() ->
                RequestSpecFactory.getRequestSpec()
                        .basePath(getBasePath())
                        .headers(getDefaultHeaders())
                        .body(payload)
                        .post(endpoint)
        );
    }

    protected Response executePut(String endpoint, Object payload) {
        return executeWithRetryAndAuth(() ->
                RequestSpecFactory.getRequestSpec()
                        .basePath(getBasePath())
                        .headers(getDefaultHeaders())
                        .body(payload)
                        .put(endpoint)
        );
    }

    protected Response executePatch(String endpoint, Object payload) {
        return executeWithRetryAndAuth(() ->
                RequestSpecFactory.getRequestSpec()
                        .basePath(getBasePath())
                        .headers(getDefaultHeaders())
                        .body(payload)
                        .patch(endpoint)
        );
    }

    protected Response executeDelete(String endpoint) {
        return executeWithRetryAndAuth(() ->
                RequestSpecFactory.getRequestSpec()
                        .basePath(getBasePath())
                        .headers(getDefaultHeaders())
                        .delete(endpoint)
        );
    }

    // Unified method for all HTTP operations
    private Response executeWithRetryAndAuth(Supplier<Response> operation) {
        // Apply authentication
        authManager.applyAuth(RequestSpecFactory.getRequestSpec());

        // Execute with retry if enabled
        if (isRetryEnabled()) {
            return retryManager.executeWithRetry(operation);
        }

        return operation.get();
    }

    // Utility methods for request modification
    public static void addHeaders(Map<String, String> headers) {
        RequestSpecFactory.addHeaders(headers);
    }

    public static void addQueryParams(Map<String, Object> params) {
        RequestSpecFactory.addQueryParams(params);
    }

    public static void addPathParams(Map<String, Object> params) {
        RequestSpecFactory.addPathParams(params);
    }

    public static void cleanup() {
        RequestSpecFactory.cleanup();
    }

    /**
     * Helper method for service health status
     */
    public boolean isServiceHealthy() {
        try {
            String healthEndpoint = getHealthCheckEndpoint();
            if (healthEndpoint == null) return true; // No health check means assume healthy

            Response response = executeGet(healthEndpoint);
            return response.getStatusCode() < 400;
        } catch (Exception e) {
            logger.warn("Service health check failed: {}", e.getMessage());
            return false;
        }
    }
}