package com.api.base;

import com.api.filters.AllureRestAssuredFilter;
import io.restassured.RestAssured;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;
import com.api.utils.ConfigManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe Request Specification Factory for parallel test execution.
 */
public class RequestSpecFactory {

    private static final Logger logger = LogManager.getLogger(RequestSpecFactory.class);

    // Thread-local storage for complete isolation
    private static final ThreadLocal<RequestSpecification> threadLocalRequestSpec = new ThreadLocal<>();
    private static final ThreadLocal<ResponseSpecification> threadLocalResponseSpec = new ThreadLocal<>();
    private static final ThreadLocal<String> threadLocalCorrelationId = new ThreadLocal<>();

    // Thread tracking
    private static final ConcurrentHashMap<String, String> activeThreads = new ConcurrentHashMap<>();
    private static final AtomicInteger threadCounter = new AtomicInteger(0);

    // Configuration cache (if needed for future enhancements)
    private static final ConcurrentHashMap<String, Object> configCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> cacheTimestamps = new ConcurrentHashMap<>();

    private static final ConfigManager config = ConfigManager.getInstance();

    // Cache settings
    private static final long CACHE_TTL_MS = 300000; // 5 minutes

    public static RequestSpecification getRequestSpec() {
        RequestSpecification spec = threadLocalRequestSpec.get();
        if (spec == null) {
            spec = createFreshRequestSpec();
            threadLocalRequestSpec.set(spec);
        }
        return spec;
    }

    public static ResponseSpecification getResponseSpec() {
        ResponseSpecification spec = threadLocalResponseSpec.get();
        if (spec == null) {
            spec = createFreshResponseSpec();
            threadLocalResponseSpec.set(spec);
        }
        return spec;
    }

    public static void updateRequestSpec(RequestSpecification newSpec) {
        threadLocalRequestSpec.set(newSpec);
    }

    /**
     * Reset the request specification for the current thread
     * Creates a fresh specification while maintaining correlation ID
     */
    public static void resetRequestSpec() {
        String currentCorrelationId = getCorrelationId();
        String threadId = Thread.currentThread().getName();

        RequestSpecification freshSpec = createFreshRequestSpec();
        threadLocalRequestSpec.set(freshSpec);

        // Restore correlation ID if it existed
        if (!currentCorrelationId.startsWith("UNKNOWN-")) {
            threadLocalCorrelationId.set(currentCorrelationId);
            ThreadContext.put("correlationId", currentCorrelationId);
        }

        logger.debug("Reset RequestSpecification for thread: {}", threadId);
    }

    /**
     * Reset the response specification for the current thread
     */
    public static void resetResponseSpec() {
        ResponseSpecification freshSpec = createFreshResponseSpec();
        threadLocalResponseSpec.set(freshSpec);
        logger.debug("Reset ResponseSpecification for thread: {}", Thread.currentThread().getName());
    }

    /**
     * Refresh cached configuration values
     * Useful when configuration changes at runtime
     */
    public static void refreshCache() {
        configCache.clear();
        cacheTimestamps.clear();
        logger.info("Configuration cache refreshed");

        // Also reset all thread specifications to apply new configuration
        resetAllThreadSpecs();
    }

    /**
     * Reset specifications for all active threads
     */
    private static void resetAllThreadSpecs() {
        activeThreads.keySet().forEach(threadId -> {
            // This would ideally notify other threads to reset their specs
            // In practice, each thread should call reset when it detects config changes
            logger.debug("Config change detected, thread should reset specs: {}", threadId);
        });
    }

    public static void cleanup() {
        threadLocalRequestSpec.remove();
        threadLocalResponseSpec.remove();
        threadLocalCorrelationId.remove();
        ThreadContext.clearAll();

        String threadId = Thread.currentThread().getName();
        activeThreads.remove(threadId);
    }

    public static String getCorrelationId() {
        String id = threadLocalCorrelationId.get();
        return id != null ? id : "UNKNOWN-" + System.currentTimeMillis();
    }

    public static void addHeaders(Map<String, String> headers) {
        RequestSpecification spec = getRequestSpec().headers(headers);
        updateRequestSpec(spec);
    }

    public static void addQueryParams(Map<String, Object> params) {
        RequestSpecification spec = getRequestSpec().queryParams(params);
        updateRequestSpec(spec);
    }

    public static void addPathParams(Map<String, Object> params) {
        RequestSpecification spec = getRequestSpec().pathParams(params);
        updateRequestSpec(spec);
    }

    private static RequestSpecification createFreshRequestSpec() {
        String threadId = Thread.currentThread().getName();
        int threadNumber = threadCounter.incrementAndGet();
        String correlationId = generateCorrelationId(threadNumber);

        threadLocalCorrelationId.set(correlationId);
        ThreadContext.put("correlationId", correlationId);
        ThreadContext.put("threadId", threadId);
        activeThreads.put(threadId, correlationId);

        RequestSpecification spec = RestAssured.given().filter(new AllureRestAssuredFilter());
        applyBaseConfiguration(spec);

        spec.header("X-Thread-ID", threadId);
        spec.header("X-Correlation-ID", correlationId);
        spec.header("X-Test-Session", getTestSessionId());

        // Apply filters
        spec.filters(
                new com.api.filters.LoggingFilter(),
                new com.api.filters.CorrelationFilter(),
                new com.api.filters.MetricsFilter()
        );

        return spec;
    }

    private static ResponseSpecification createFreshResponseSpec() {
        ResponseSpecification spec = RestAssured.expect();
        int timeout = getCachedConfig("api.timeout", Integer.class, 30000);
        spec.time(org.hamcrest.Matchers.lessThan((long) timeout));
        return spec;
    }

    private static void applyBaseConfiguration(RequestSpecification spec) {
        String baseUri = getCachedConfig("api.base.url", String.class, "https://jsonplaceholder.typicode.com");
        String basePath = getCachedConfig("api.base.path", String.class, "/");

        spec.baseUri(baseUri);
        spec.basePath(basePath);

        int connectionTimeout = getCachedConfig("api.connection.timeout", Integer.class, 10000);
        int socketTimeout = getCachedConfig("api.socket.timeout", Integer.class, 30000);

        spec.config(RestAssured.config()
                .httpClient(io.restassured.config.HttpClientConfig.httpClientConfig()
                        .setParam("http.connection.timeout", connectionTimeout)
                        .setParam("http.socket.timeout", socketTimeout)
                )
        );

        boolean relaxedSSL = getCachedConfig("api.ssl.relaxed", Boolean.class, false);
        if (relaxedSSL) {
            spec.relaxedHTTPSValidation();
        }

        String proxyHost = getCachedConfig("api.proxy.host", String.class, null);
        if (proxyHost != null) {
            int proxyPort = getCachedConfig("api.proxy.port", Integer.class, 8080);
            spec.proxy(proxyHost, proxyPort);
        }
    }

    /**
     * Get cached configuration value with TTL support
     */
    @SuppressWarnings("unchecked")
    private static <T> T getCachedConfig(String key, Class<T> type, T defaultValue) {
        String cacheKey = key + ":" + type.getSimpleName();
        Long timestamp = cacheTimestamps.get(cacheKey);

        // Check if cache is valid
        if (timestamp != null && (System.currentTimeMillis() - timestamp) < CACHE_TTL_MS) {
            Object cachedValue = configCache.get(cacheKey);
            if (cachedValue != null) {
                return (T) cachedValue;
            }
        }

        // Cache miss or expired - fetch and cache
        T value = getConfigValue(key, type, defaultValue);

        if (value != null) {
            configCache.put(cacheKey, value);
            cacheTimestamps.put(cacheKey, System.currentTimeMillis());
        } else {
            logger.warn("Configuration value for key '{}' is null, skipping cache", key);
        }

        logger.debug("Cached configuration: {} = {}", key, value);
        return value != null ? value : defaultValue;
    }


    /**
     * Get configuration value from ConfigManager
     */
    private static <T> T getConfigValue(String key, Class<T> type, T defaultValue) {
        if (type == String.class) {
            return type.cast(config.getProperty(key, (String) defaultValue));
        } else if (type == Integer.class || type == int.class) {
            return type.cast(config.getIntProperty(key, (Integer) defaultValue));
        } else if (type == Boolean.class || type == boolean.class) {
            return type.cast(config.getBooleanProperty(key, (Boolean) defaultValue));
        } else if (type == Long.class || type == long.class) {
            // You might need to add getLongProperty to your ConfigManager
            try {
                String value = config.getProperty(key);
                return value != null ? type.cast(Long.parseLong(value)) : defaultValue;
            } catch (NumberFormatException e) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    private static String generateCorrelationId(int threadNumber) {
        return "REQ-" + threadNumber + "-" + System.currentTimeMillis();
    }

    private static String getTestSessionId() {
        return "SESS-" + System.currentTimeMillis();
    }

    /**
     * Get active threads count for monitoring
     */
    public static int getActiveThreadsCount() {
        return activeThreads.size();
    }

    /**
     * Get all active correlation IDs for debugging
     */
    public static Map<String, String> getActiveCorrelationIds() {
        return new ConcurrentHashMap<>(activeThreads);
    }

    /**
     * Check if current thread has a valid specification
     */
    public static boolean hasValidSpec() {
        return threadLocalRequestSpec.get() != null && threadLocalResponseSpec.get() != null;
    }
}