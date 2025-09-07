package com.api.utils;

import com.api.base.RequestSpecFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Enhanced Logging Strategy System for Phase 2.
 * Provides intelligent logging with context management, performance monitoring,
 * structured output for CI/CD, and dynamic log level control.
 */
public class EnhancedLoggingManager {

    private static final Logger logger = LogManager.getLogger(EnhancedLoggingManager.class);
    private static volatile EnhancedLoggingManager instance;

    // Configuration and context
    private final EnhancedConfigManager configManager;
    private final ConcurrentHashMap<String, LogContext> activeContexts;
    private final ConcurrentHashMap<String, PerformanceMetric> performanceMetrics;

    // Dynamic logging control
    private final ConcurrentHashMap<String, String> dynamicLogLevels;
    private final Set<String> sensitiveKeys;

    // Logging statistics
    private final AtomicLong totalLogEntries;
    private final ConcurrentHashMap<String, AtomicLong> logLevelCounts;

    private EnhancedLoggingManager() {
        this.configManager = EnhancedConfigManager.getInstance();
        this.activeContexts = new ConcurrentHashMap<>();
        this.performanceMetrics = new ConcurrentHashMap<>();
        this.dynamicLogLevels = new ConcurrentHashMap<>();
        this.sensitiveKeys = ConcurrentHashMap.newKeySet();
        this.totalLogEntries = new AtomicLong(0);
        this.logLevelCounts = new ConcurrentHashMap<>();

        initializeLoggingManager();
    }

    public static EnhancedLoggingManager getInstance() {
        if (instance == null) {
            synchronized (EnhancedLoggingManager.class) {
                if (instance == null) {
                    instance = new EnhancedLoggingManager();
                }
            }
        }
        return instance;
    }

    /**
     * Initialize enhanced logging system
     */
    private void initializeLoggingManager() {
        logger.info("Initializing Enhanced Logging Management System");

        // Setup sensitive data patterns
        setupSensitiveDataPatterns();

        // Configure structured logging for CI/CD
        configureStructuredLogging();

        // Setup performance monitoring
        setupPerformanceMonitoring();

        // Initialize log level tracking
        initializeLogLevelTracking();

        logger.info("Enhanced Logging Management System initialized");
    }

    /**
     * Setup patterns for sensitive data masking
     */
    private void setupSensitiveDataPatterns() {
        sensitiveKeys.add("password");
        sensitiveKeys.add("secret");
        sensitiveKeys.add("token");
        sensitiveKeys.add("key");
        sensitiveKeys.add("credential");
        sensitiveKeys.add("authorization");
        sensitiveKeys.add("auth");
        sensitiveKeys.add("bearer");
        sensitiveKeys.add("apikey");
        sensitiveKeys.add("api_key");
        sensitiveKeys.add("private");

        logger.debug("Configured {} sensitive data patterns for masking", sensitiveKeys.size());
    }

    /**
     * Configure structured logging for CI/CD environments
     */
    private void configureStructuredLogging() {
        String environment = configManager.getCurrentProfile();
        boolean isCiEnvironment = "ci".equals(environment) || "prod".equals(environment);

        if (isCiEnvironment) {
            // Enable structured JSON logging
            setGlobalContextProperty("structured.logging.enabled", "true");
            setGlobalContextProperty("log.format", "JSON");
        }

        // Set environment context
        setGlobalContextProperty("environment", environment);
        setGlobalContextProperty("framework.version", "2.0");
        setGlobalContextProperty("session.id", generateSessionId());

        logger.info("Configured structured logging for environment: {}", environment);
    }

    /**
     * Setup performance monitoring
     */
    private void setupPerformanceMonitoring() {
        boolean performanceMonitoring = configManager.getProperty("performance.monitoring.enabled", Boolean.class, false);

        if (performanceMonitoring) {
            setGlobalContextProperty("performance.monitoring", "enabled");
            logger.info("Performance monitoring enabled in logging");
        }
    }

    /**
     * Initialize log level tracking
     */
    private void initializeLogLevelTracking() {
        Arrays.asList("DEBUG", "INFO", "WARN", "ERROR", "FATAL").forEach(level ->
                logLevelCounts.put(level, new AtomicLong(0)));
    }

    /**
     * Create logging context for operation
     */
    public LogContext createContext(String operationName) {
        String contextId = generateContextId(operationName);
        LogContext context = new LogContext(contextId, operationName, System.currentTimeMillis());

        activeContexts.put(contextId, context);

        // Set thread context
        ThreadContext.put("contextId", contextId);
        ThreadContext.put("operationName", operationName);
        ThreadContext.put("startTime", String.valueOf(context.startTime));

        logger.debug("Created logging context: {} for operation: {}", contextId, operationName);
        return context;
    }

    /**
     * Enhanced structured logging with context
     */
    public void logWithContext(String level, String message, Object... params) {
        incrementLogLevelCount(level);
        totalLogEntries.incrementAndGet();

        // Get current context
        LogContext context = getCurrentContext();

        // Enhance message with context if available
        String enhancedMessage = context != null ?
                String.format("[%s] %s", context.operationName, message) : message;

        // Mask sensitive data in parameters
        Object[] maskedParams = maskSensitiveData(params);

        // Log with appropriate level
        Logger contextLogger = LogManager.getLogger(getCallerClassName());
        switch (level.toUpperCase()) {
            case "DEBUG":
                contextLogger.debug(enhancedMessage, maskedParams);
                break;
            case "INFO":
                contextLogger.info(enhancedMessage, maskedParams);
                break;
            case "WARN":
                contextLogger.warn(enhancedMessage, maskedParams);
                break;
            case "ERROR":
                contextLogger.error(enhancedMessage, maskedParams);
                break;
            default:
                contextLogger.info(enhancedMessage, maskedParams);
        }
    }

    /**
     * Log performance metrics
     */
    public void logPerformanceMetric(String metricName, long value, String unit) {
        PerformanceMetric metric = new PerformanceMetric(metricName, value, unit, System.currentTimeMillis());
        performanceMetrics.put(metricName + "_" + System.currentTimeMillis(), metric);

        // Log to performance logger
        Logger perfLogger = LogManager.getLogger("PERFORMANCE_METRICS");
        perfLogger.info("METRIC: {}={}{}  [context={}]",
                metricName, value, unit, getCurrentContextId());

        // Cleanup old metrics
        cleanupOldMetrics();
    }

    /**
     * Log HTTP request/response details
     */
    public void logHttpTraffic(String method, String url, int statusCode, long responseTime,
                               Map<String, String> headers, String requestBody, String responseBody) {

        Logger httpLogger = LogManager.getLogger("HTTP_TRAFFIC");
        String correlationId = RequestSpecFactory.getCorrelationId();

        // Create structured log entry
        StringBuilder logEntry = new StringBuilder();
        logEntry.append("HTTP_REQUEST: ").append(method).append(" ").append(url)
                .append(" | Status: ").append(statusCode)
                .append(" | Time: ").append(responseTime).append("ms")
                .append(" | Correlation: ").append(correlationId);

        // Add headers (masked)
        if (headers != null && !headers.isEmpty()) {
            logEntry.append(" | Headers: ");
            headers.forEach((key, value) -> {
                String maskedValue = isSensitiveKey(key) ? "****" : value;
                logEntry.append(key).append("=").append(maskedValue).append(";");
            });
        }

        // Add bodies if logging enabled
        boolean logBodies = configManager.getProperty("logging.include.request.body", Boolean.class, false);
        if (logBodies) {
            if (requestBody != null && !requestBody.trim().isEmpty()) {
                logEntry.append(" | RequestBody: ").append(maskSensitiveDataInJson(requestBody));
            }
            if (responseBody != null && !responseBody.trim().isEmpty()) {
                logEntry.append(" | ResponseBody: ").append(truncateIfTooLong(responseBody, 1000));
            }
        }

        httpLogger.info(logEntry.toString());
    }

    /**
     * Dynamic log level control
     */
    public void setLogLevel(String loggerName, String level) {
        try {
            LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
            Configuration config = ctx.getConfiguration();

            LoggerConfig loggerConfig = config.getLoggerConfig(loggerName);
            loggerConfig.setLevel(org.apache.logging.log4j.Level.valueOf(level.toUpperCase()));

            ctx.updateLoggers();

            dynamicLogLevels.put(loggerName, level);
            logger.info("Changed log level for '{}' to '{}'", loggerName, level);

        } catch (Exception e) {
            logger.error("Failed to set log level for '{}' to '{}': {}", loggerName, level, e.getMessage());
        }
    }

    /**
     * Get current log level
     */
    public String getLogLevel(String loggerName) {
        return dynamicLogLevels.getOrDefault(loggerName, "INFO");
    }

    /**
     * Close logging context
     */
    public void closeContext(String contextId) {
        LogContext context = activeContexts.remove(contextId);
        if (context != null) {
            long duration = System.currentTimeMillis() - context.startTime;

            // Log context completion
            logger.debug("Closed logging context: {} (duration: {}ms)", contextId, duration);

            // Record performance metric
            logPerformanceMetric("context_duration_" + context.operationName, duration, "ms");
        }

        // Clear thread context
        ThreadContext.remove("contextId");
        ThreadContext.remove("operationName");
        ThreadContext.remove("startTime");
    }

    /**
     * Cleanup thread-local logging context
     */
    public void cleanupThreadContext() {
        ThreadContext.clearAll();

        String threadName = Thread.currentThread().getName();
        logger.debug("Cleaned up thread logging context for: {}", threadName);
    }

    /**
     * Get current logging context
     */
    private LogContext getCurrentContext() {
        String contextId = ThreadContext.get("contextId");
        return contextId != null ? activeContexts.get(contextId) : null;
    }

    /**
     * Get current context ID
     */
    private String getCurrentContextId() {
        return ThreadContext.get("contextId");
    }

    /**
     * Generate unique context ID
     */
    private String generateContextId(String operationName) {
        return String.format("CTX-%s-%08X", operationName.toUpperCase(),
                System.currentTimeMillis() & 0xFFFFFFFF);
    }

    /**
     * Generate session ID
     */
    private String generateSessionId() {
        return "SESSION-" + System.currentTimeMillis() + "-" +
               Integer.toHexString(Objects.hash(Thread.currentThread().getName()));
    }

    /**
     * Set global context property
     */
    private void setGlobalContextProperty(String key, String value) {
        ThreadContext.put(key, value);
    }

    /**
     * Mask sensitive data in parameters
     */
    private Object[] maskSensitiveData(Object[] params) {
        if (params == null || params.length == 0) {
            return params;
        }

        Object[] masked = new Object[params.length];
        for (int i = 0; i < params.length; i++) {
            masked[i] = maskSensitiveValue(params[i]);
        }

        return masked;
    }

    /**
     * Mask sensitive value
     */
    private Object maskSensitiveValue(Object value) {
        if (value == null) {
            return null;
        }

        String strValue = value.toString();

        // Check if it's a key-value pair pattern
        if (strValue.contains("=") && containsSensitiveKey(strValue)) {
            return maskKeyValuePairs(strValue);
        }

        // Check if it's JSON
        if (strValue.trim().startsWith("{") || strValue.trim().startsWith("[")) {
            return maskSensitiveDataInJson(strValue);
        }

        return value;
    }

    /**
     * Check if string contains sensitive keys
     */
    private boolean containsSensitiveKey(String value) {
        String lowerValue = value.toLowerCase();
        return sensitiveKeys.stream().anyMatch(lowerValue::contains);
    }

    /**
     * Check if key is sensitive
     */
    private boolean isSensitiveKey(String key) {
        String lowerKey = key.toLowerCase();
        return sensitiveKeys.stream().anyMatch(lowerKey::contains);
    }

    /**
     * Mask key-value pairs
     */
    private String maskKeyValuePairs(String input) {
        String[] pairs = input.split(",");
        StringBuilder result = new StringBuilder();

        for (String pair : pairs) {
            if (pair.contains("=")) {
                String[] keyValue = pair.split("=", 2);
                String key = keyValue[0].trim();

                if (isSensitiveKey(key)) {
                    result.append(key).append("=****");
                } else {
                    result.append(pair);
                }
            } else {
                result.append(pair);
            }

            if (!pair.equals(pairs[pairs.length - 1])) {
                result.append(",");
            }
        }

        return result.toString();
    }

    /**
     * Mask sensitive data in JSON
     */
    private String maskSensitiveDataInJson(String json) {
        String result = json;

        for (String sensitiveKey : sensitiveKeys) {
            // Pattern to match "key":"value" or 'key':'value'
            String pattern = String.format("(\"%s\"|'%s')\\s*:\\s*(\"[^\"]*\"|'[^']*')", sensitiveKey, sensitiveKey);
            result = result.replaceAll("(?i)" + pattern, "$1:\"****\"");
        }

        return result;
    }

    /**
     * Truncate string if too long
     */
    private String truncateIfTooLong(String input, int maxLength) {
        if (input.length() <= maxLength) {
            return input;
        }
        return input.substring(0, maxLength) + "...[truncated]";
    }

    /**
     * Get caller class name
     */
    private String getCallerClassName() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        // Skip this method, logWithContext, and one more level
        if (stack.length > 3) {
            return stack[3].getClassName();
        }
        return this.getClass().getName();
    }

    /**
     * Increment log level count
     */
    private void incrementLogLevelCount(String level) {
        AtomicLong counter = logLevelCounts.get(level.toUpperCase());
        if (counter != null) {
            counter.incrementAndGet();
        }
    }

    /**
     * Cleanup old performance metrics
     */
    private void cleanupOldMetrics() {
        long cutoffTime = System.currentTimeMillis() - 3600000; // 1 hour ago

        performanceMetrics.entrySet().removeIf(entry -> entry.getValue().timestamp < cutoffTime);
    }

    /**
     * Get logging statistics
     */
    public LoggingStatistics getLoggingStatistics() {
        return new LoggingStatistics(
                totalLogEntries.get(),
                new HashMap<>(logLevelCounts),
                activeContexts.size(),
                performanceMetrics.size(),
                dynamicLogLevels.size()
        );
    }

    // Supporting classes

    /**
     * Log Context
     */
    public static class LogContext {
        public final String contextId;
        public final String operationName;
        public final long startTime;

        public LogContext(String contextId, String operationName, long startTime) {
            this.contextId = contextId;
            this.operationName = operationName;
            this.startTime = startTime;
        }

        public long getDuration() {
            return System.currentTimeMillis() - startTime;
        }
    }

    /**
     * Performance Metric
     */
    private static class PerformanceMetric {
        public final String name;
        public final long value;
        public final String unit;
        public final long timestamp;

        public PerformanceMetric(String name, long value, String unit, long timestamp) {
            this.name = name;
            this.value = value;
            this.unit = unit;
            this.timestamp = timestamp;
        }
    }

    /**
     * Logging Statistics
     */
    public static class LoggingStatistics {
        public final long totalLogEntries;
        public final Map<String, AtomicLong> logLevelCounts;
        public final int activeContexts;
        public final int performanceMetrics;
        public final int dynamicLogLevels;

        public LoggingStatistics(long totalLogEntries, Map<String, AtomicLong> logLevelCounts,
                                 int activeContexts, int performanceMetrics, int dynamicLogLevels) {
            this.totalLogEntries = totalLogEntries;
            this.logLevelCounts = logLevelCounts;
            this.activeContexts = activeContexts;
            this.performanceMetrics = performanceMetrics;
            this.dynamicLogLevels = dynamicLogLevels;
        }

        @Override
        public String toString() {
            return String.format("LogStats{total=%d, contexts=%d, metrics=%d, dynamicLevels=%d}",
                    totalLogEntries, activeContexts, performanceMetrics, dynamicLogLevels);
        }
    }
}