package com.api.base;

import io.restassured.response.Response;
import com.api.utils.ConfigManager;
import com.api.utils.RetryManager;
import com.api.base.AuthenticationManager.AuthStrategy;

import java.util.Map;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * BaseService optimized for Phase 2 (enhanced API handling, thread-safe, retryable)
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

        setupBaseConfiguration();
        configureAuthentication();
        performHealthCheck();
    }

    protected abstract String getBasePath();

    protected abstract Map<String, String> getDefaultHeaders();

    protected abstract AuthStrategy getAuthStrategy();

    protected String getBaseUri() {
        return configManager.getProperty("api.base.url");
    }

    protected int getTimeout() {
        return configManager.getIntProperty("api.timeout", 30000);
    }

    protected boolean isRetryEnabled() {
        return configManager.getBooleanProperty("retry.enabled", true);
    }

    private void setupBaseConfiguration() {
        logger.info("Initializing service: BaseURI={}, BasePath={}", getBaseUri(), getBasePath());
    }

    private void configureAuthentication() {
        AuthStrategy authStrategy = getAuthStrategy();
        if (authStrategy != null) {
            authManager.configureAuth(authStrategy);
            logger.info("Authentication configured: {}", authStrategy.getClass().getSimpleName());
        }
    }

    private void performHealthCheck() {
        if (configManager.getBooleanProperty("health.check.enabled", true)) {
            try {
                String healthEndpoint = getHealthCheckEndpoint();
                if (healthEndpoint != null) {
                    Response response = executeGet(healthEndpoint);
                    if (response.getStatusCode() >= 400) {
                        logger.warn("Health check failed for service: {}", getClass().getSimpleName());
                    } else {
                        logger.info("Health check passed for service: {}", getClass().getSimpleName());
                    }
                }
            } catch (Exception e) {
                logger.warn("Health check skipped: {}", e.getMessage());
            }
        }
    }

    protected String getHealthCheckEndpoint() {
        return null;
    }

    // ===== HTTP METHODS =====

    protected Response executeGet(String endpoint) {
        return executeWithRetry(() -> {
            applyServiceConfiguration();
            return RequestSpecFactory.getRequestSpec()
                    .when()
                    .get(getBasePath() + endpoint)
                    .then()
                    .spec(RequestSpecFactory.getResponseSpec())
                    .extract()
                    .response();
        });
    }

    protected Response executePost(String endpoint, Object payload) {
        return executeWithRetry(() -> {
            applyServiceConfiguration();
            return RequestSpecFactory.getRequestSpec()
                    .body(payload)
                    .when()
                    .post(getBasePath() + endpoint)
                    .then()
                    .spec(RequestSpecFactory.getResponseSpec())
                    .extract()
                    .response();
        });
    }

    protected Response executePut(String endpoint, Object payload) {
        return executeWithRetry(() -> {
            applyServiceConfiguration();
            return RequestSpecFactory.getRequestSpec()
                    .body(payload)
                    .when()
                    .put(getBasePath() + endpoint)
                    .then()
                    .spec(RequestSpecFactory.getResponseSpec())
                    .extract()
                    .response();
        });
    }

    protected Response executePatch(String endpoint, Object payload) {
        return executeWithRetry(() -> {
            applyServiceConfiguration();
            return RequestSpecFactory.getRequestSpec()
                    .body(payload)
                    .when()
                    .patch(getBasePath() + endpoint)
                    .then()
                    .spec(RequestSpecFactory.getResponseSpec())
                    .extract()
                    .response();
        });
    }

    protected Response executeDelete(String endpoint) {
        return executeWithRetry(() -> {
            applyServiceConfiguration();
            return RequestSpecFactory.getRequestSpec()
                    .when()
                    .delete(getBasePath() + endpoint)
                    .then()
                    .spec(RequestSpecFactory.getResponseSpec())
                    .extract()
                    .response();
        });
    }

    private void applyServiceConfiguration() {
        Map<String, String> defaultHeaders = getDefaultHeaders();
        if (!defaultHeaders.isEmpty()) {
            RequestSpecFactory.addHeaders(defaultHeaders);
        }
        if (authManager.hasValidAuth()) {
            authManager.applyAuth(RequestSpecFactory.getRequestSpec());
        }
    }

    private Response executeWithRetry(Supplier<Response> operation) {
        if (isRetryEnabled()) {
            return retryManager.executeWithRetry(operation);
        }
        return operation.get();
    }

    public static void cleanup() {
        RequestSpecFactory.cleanup();
    }

    protected void addHeaders(Map<String, String> headers) {
        RequestSpecFactory.addHeaders(headers);
    }

    protected void addQueryParams(Map<String, Object> params) {
        RequestSpecFactory.addQueryParams(params);
    }

    protected void addPathParams(Map<String, Object> params) {
        RequestSpecFactory.addPathParams(params);
    }
}
