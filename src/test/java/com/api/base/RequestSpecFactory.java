package com.api.base;

import io.restassured.RestAssured;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;
import com.api.utils.ConfigManager; // Use the original for now
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe Request Specification Factory for parallel test execution.
 * A functional version for initial integration. Advanced features can be added later.
 */
public class RequestSpecFactory {

    private static final Logger logger = LogManager.getLogger(RequestSpecFactory.class);

    // Thread-local storage for complete isolation
    private static final ThreadLocal<RequestSpecification> threadLocalRequestSpec = new ThreadLocal<>();
    private static final ThreadLocal<ResponseSpecification> threadLocalResponseSpec = new ThreadLocal<>();
    private static final ThreadLocal<String> threadLocalCorrelationId = new ThreadLocal<>();

    // Simple thread tracking
    private static final ConcurrentHashMap<String, String> activeThreads = new ConcurrentHashMap<>();
    private static final AtomicInteger threadCounter = new AtomicInteger(0);

    // Use the original config manager for now
    private static final ConfigManager config = ConfigManager.getInstance();

    /**
     * Get thread-local RequestSpecification with full isolation
     */
    public static RequestSpecification getRequestSpec() {
        RequestSpecification spec = threadLocalRequestSpec.get();
        if (spec == null) {
            spec = createFreshRequestSpec();
            threadLocalRequestSpec.set(spec);
        }
        return spec;
    }

    /**
     * Get thread-local ResponseSpecification with full isolation
     */
    public static ResponseSpecification getResponseSpec() {
        ResponseSpecification spec = threadLocalResponseSpec.get();
        if (spec == null) {
            spec = createFreshResponseSpec();
            threadLocalResponseSpec.set(spec);
        }
        return spec;
    }

    /**
     * NEW METHOD: Update the thread-local RequestSpecification
     */
    public static void updateRequestSpec(RequestSpecification newSpec) {
        threadLocalRequestSpec.set(newSpec);
        logger.debug("Updated RequestSpecification for thread: {}", Thread.currentThread().getName());
    }

    /**
     * NEW METHOD: Clean up the current thread's specifications
     */
    public static void cleanupThread() {
        threadLocalRequestSpec.remove();
        threadLocalResponseSpec.remove();
        threadLocalCorrelationId.remove();
        ThreadContext.clearAll();

        String threadId = Thread.currentThread().getName();
        activeThreads.remove(threadId);
        logger.debug("Cleaned up specifications for thread: {}", threadId);
    }

    /**
     * NEW METHOD: Get the current thread's correlation ID
     */
    public static String getCorrelationId() {
        String id = threadLocalCorrelationId.get();
        return id != null ? id : "UNKNOWN-" + System.currentTimeMillis();
    }

    /**
     * Create a completely fresh RequestSpecification
     */
    private static RequestSpecification createFreshRequestSpec() {
        String threadId = Thread.currentThread().getName();
        int threadNumber = threadCounter.incrementAndGet();
        String correlationId = generateCorrelationId(threadNumber);

        // Store correlation ID in thread context
        threadLocalCorrelationId.set(correlationId);
        ThreadContext.put("correlationId", correlationId);
        ThreadContext.put("threadId", threadId);
        ThreadContext.put("threadNumber", String.valueOf(threadNumber));

        // Track active thread
        activeThreads.put(threadId, correlationId);

        // Create fresh specification
        RequestSpecification spec = RestAssured.given();

        // Apply base configuration
        applyBaseConfiguration(spec);

        // Apply thread-specific headers
        spec.header("X-Thread-ID", threadId);
        spec.header("X-Correlation-ID", correlationId);
        spec.header("X-Test-Session", getTestSessionId());

        // Apply filters (moved from BaseService.configureFilters())
        spec.filters(
                new com.api.filters.LoggingFilter(),
                new com.api.filters.CorrelationFilter(),
                new com.api.filters.MetricsFilter()
        );

        logger.debug("Fresh RequestSpecification created for thread {} with correlation ID: {}", threadId, correlationId);
        return spec;
    }

    /**
     * Create a completely fresh ResponseSpecification
     */
    private static ResponseSpecification createFreshResponseSpec() {
        ResponseSpecification spec = RestAssured.expect();
        int timeout = config.getIntProperty("api.timeout", 30000);
        spec.time(org.hamcrest.Matchers.lessThan((long) timeout));
        return spec;
    }

    /**
     * Apply base configuration
     */
    private static void applyBaseConfiguration(RequestSpecification spec) {
        // Base URI and Path - Use config directly without complex caching for now
        String baseUri = config.getProperty("api.base.url", "https://jsonplaceholder.typicode.com");
        String basePath = config.getProperty("api.base.path", "/");
        spec.baseUri(baseUri);
        spec.basePath(basePath);

        // Timeouts
        int connectionTimeout = config.getIntProperty("api.connection.timeout", 10000);
        int socketTimeout = config.getIntProperty("api.socket.timeout", 30000);
        spec.config(RestAssured.config()
                .httpClient(io.restassured.config.HttpClientConfig.httpClientConfig()
                        .setParam("http.connection.timeout", connectionTimeout)
                        .setParam("http.socket.timeout", socketTimeout)
                        .setParam("http.connection-manager.timeout", connectionTimeout)
                )
        );

        // Default headers
        // NOTE: This is a temporary solution. We need to decide how to get default headers.
        // For now, let's use a minimal set.
        spec.header("Content-Type", "application/json");
        spec.header("Accept", "application/json");

        // SSL Configuration
        boolean relaxedSSL = config.getBooleanProperty("api.ssl.relaxed", false);
        if (relaxedSSL) {
            spec.relaxedHTTPSValidation();
        }

        // Proxy configuration
        String proxyHost = config.getProperty("api.proxy.host");
        if (proxyHost != null) {
            int proxyPort = config.getIntProperty("api.proxy.port", 8080);
            spec.proxy(proxyHost, proxyPort);
        }
    }

    // --- Simple Helper Methods (to be enhanced later) ---

    private static String generateCorrelationId(int threadNumber) {
        return "REQ-" + threadNumber + "-" + System.currentTimeMillis();
    }

    private static String getTestSessionId() {
        return "SESS-" + System.currentTimeMillis();
    }
}