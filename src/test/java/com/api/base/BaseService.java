package com.api.base;

import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;
import com.api.utils.ConfigManager;
import com.api.utils.RetryManager;
import com.api.base.AuthenticationManager.AuthStrategy;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Abstract base service providing common functionality for all API services.
 * Implements Template Method pattern for consistent API interaction patterns.
 * Thread-safe design supporting parallel test execution.
 */
public abstract class BaseService {

    protected static final Logger logger = LogManager.getLogger(BaseService.class);
    private static final Map<String, RequestSpecification> specCache = new ConcurrentHashMap<>();

    protected final ConfigManager configManager;
    protected final AuthenticationManager authManager;
    protected final RetryManager retryManager;

    // Thread-local specifications for parallel execution safety
    private static final ThreadLocal<RequestSpecification> requestSpec = new ThreadLocal<>();
    private static final ThreadLocal<ResponseSpecification> responseSpec = new ThreadLocal<>();

    protected BaseService() {
        this.configManager = ConfigManager.getInstance();
        this.authManager = AuthenticationManager.getInstance();
        this.retryManager = RetryManager.getInstance();
        initializeService();

    }

    /**
     * Template method for service initialization.
     * Subclasses can override specific steps while maintaining the overall flow.
     */
    private void initializeService() {
        setupBaseConfiguration();
        configureAuthentication();
        setupRequestSpecification();
        setupResponseSpecification();
        configureFilters();
        performHealthCheck();
    }

    /**
     * Abstract methods to be implemented by concrete services
     */
    protected abstract String getBasePath();
    protected abstract Map<String, String> getDefaultHeaders();
    protected abstract AuthStrategy getAuthStrategy();

    /**
     * Optional override points for specialized behavior
     */
    protected String getBaseUri() {
        return configManager.getProperty("api.base.url");
    }

    protected int getTimeout() {
        return configManager.getIntProperty("api.timeout", 30000);
    }

    protected boolean isRetryEnabled() {
        return configManager.getBooleanProperty("api.retry.enabled", true);
    }

    /**
     * Setup base configuration for the service
     */
    private void setupBaseConfiguration() {
        String baseUri = getBaseUri();
        String basePath = getBasePath();

        logger.info("Initializing service: BaseURI={}, BasePath={}", baseUri, basePath);

        RestAssured.baseURI = baseUri;
        RestAssured.basePath = basePath;
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    /**
     * Configure authentication for the service
     */
    private void configureAuthentication() {
        AuthStrategy authStrategy = getAuthStrategy();
        if (authStrategy != null) {
            authManager.configureAuth(authStrategy);
            logger.info("Authentication configured: {}", authStrategy.getClass().getSimpleName());
        }
    }

    /**
     * Setup thread-local request specification
     */
    private void setupRequestSpecification() {
        RequestSpecification spec = RestAssured.given()
                .headers(getDefaultHeaders());

        // Apply authentication if available
        if (authManager.hasValidAuth()) {
            spec = authManager.applyAuth(spec);
        }

        requestSpec.set(spec);
    }

    /**
     * Setup response specification with common expectations
     */
    private void setupResponseSpecification() {
        ResponseSpecification spec = RestAssured.expect()
                .time(org.hamcrest.Matchers.lessThan((long) getTimeout()));

        responseSpec.set(spec);
    }

    /**
     * Configure REST Assured filters for logging and monitoring
     */
    private void configureFilters() {
        getRequestSpec().filters(
                new com.api.filters.LoggingFilter(),
                new com.api.filters.CorrelationFilter(),
                new com.api.filters.MetricsFilter()
        );
    }

    /**
     * Perform health check to ensure service is accessible
     */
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
                logger.warn("Health check skipped due to error: {}", e.getMessage());
            }
        }
    }

    /**
     * Optional health check endpoint - override if service provides one
     */
    protected String getHealthCheckEndpoint() {
        return null; // Override in concrete services if health check is available
    }

    // Core HTTP Methods with built-in retry logic

    /**
     * Execute GET request with retry logic
     */
    protected Response executeGet(String endpoint) {
        return executeWithRetry(() ->
                getRequestSpec()
                        .when()
                        .get(endpoint)
                        .then()
                        .spec(getResponseSpec())
                        .extract()
                        .response()
        );
    }

    /**
     * Execute POST request with retry logic
     */
    protected Response executePost(String endpoint, Object payload) {
        return executeWithRetry(() ->
                getRequestSpec()
                        .body(payload)
                        .when()
                        .post(endpoint)
                        .then()
                        .spec(getResponseSpec())
                        .extract()
                        .response()
        );
    }

    /**
     * Execute PUT request with retry logic
     */
    protected Response executePut(String endpoint, Object payload) {
        return executeWithRetry(() ->
                getRequestSpec()
                        .body(payload)
                        .when()
                        .put(endpoint)
                        .then()
                        .spec(getResponseSpec())
                        .extract()
                        .response()
        );
    }

    /**
     * Execute DELETE request with retry logic
     */
    protected Response executeDelete(String endpoint) {
        return executeWithRetry(() ->
                getRequestSpec()
                        .when()
                        .delete(endpoint)
                        .then()
                        .spec(getResponseSpec())
                        .extract()
                        .response()
        );
    }

    /**
     * Execute PATCH request with retry logic
     */
    protected Response executePatch(String endpoint, Object payload) {
        return executeWithRetry(() ->
                getRequestSpec()
                        .body(payload)
                        .when()
                        .patch(endpoint)
                        .then()
                        .spec(getResponseSpec())
                        .extract()
                        .response()
        );
    }

    /**
     * Generic retry execution wrapper
     */
    private Response executeWithRetry(java.util.function.Supplier<Response> operation) {
        if (isRetryEnabled()) {
            return retryManager.executeWithRetry(operation);
        } else {
            return operation.get();
        }
    }

    // Thread-safe getters for specifications

    protected RequestSpecification getRequestSpec() {
        RequestSpecification spec = requestSpec.get();
        if (spec == null) {
            setupRequestSpecification();
            spec = requestSpec.get();
        }
        return spec;
    }

    protected ResponseSpecification getResponseSpec() {
        ResponseSpecification spec = responseSpec.get();
        if (spec == null) {
            setupResponseSpecification();
            spec = responseSpec.get();
        }
        return spec;
    }

    /**
     * Update request specification with additional headers
     */
    protected void addHeaders(Map<String, String> headers) {
        RequestSpecification spec = getRequestSpec().headers(headers);
        requestSpec.set(spec);
    }

    /**
     * Update request specification with query parameters
     */
    protected void addQueryParams(Map<String, Object> params) {
        RequestSpecification spec = getRequestSpec().queryParams(params);
        requestSpec.set(spec);
    }

    /**
     * Update request specification with path parameters
     */
    protected void addPathParams(Map<String, Object> params) {
        RequestSpecification spec = getRequestSpec().pathParams(params);
        requestSpec.set(spec);
    }

    /**
     * Clean up thread-local variables to prevent memory leaks
     */
    public static void cleanup() {
        requestSpec.remove();
        responseSpec.remove();
    }

    /**
     * Utility method for debugging - logs current request specification
     */
    protected void logCurrentRequestSpec() {
        logger.debug("Current Request Spec for thread {}: Headers={}, BaseURI={}, BasePath={}",
                Thread.currentThread().getName(),
                getRequestSpec().toString(),
                RestAssured.baseURI,
                RestAssured.basePath);
    }
}