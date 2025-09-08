package com.api.utils;

import com.api.base.AuthenticationManager;
import com.api.base.RequestSpecFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Advanced Error Handling and Resilience System for Phase 2.
 * Provides comprehensive error management with circuit breaker pattern,
 * intelligent retry mechanisms, failure categorization, and recovery strategies.
 */
public class ErrorHandlingManager {

    private static final Logger logger = LogManager.getLogger(ErrorHandlingManager.class);
    private static volatile ErrorHandlingManager instance;

    // Configuration
    private final EnhancedConfigManager configManager;

    // Error tracking and analytics
    private final ConcurrentHashMap<String, ErrorStatistics> errorStats;
    private final ConcurrentHashMap<String, CircuitBreaker> circuitBreakers;
    private final ConcurrentHashMap<Class<? extends Exception>, ErrorClassification> errorClassifications;

    // Recovery strategies registry
    private final ConcurrentHashMap<String, RecoveryStrategy> recoveryStrategies;

    private ErrorHandlingManager() {
        this.configManager = EnhancedConfigManager.getInstance();
        this.errorStats = new ConcurrentHashMap<>();
        this.circuitBreakers = new ConcurrentHashMap<>();
        this.errorClassifications = new ConcurrentHashMap<>();
        this.recoveryStrategies = new ConcurrentHashMap<>();

        initializeErrorHandling();
    }

    public static ErrorHandlingManager getInstance() {
        if (instance == null) {
            synchronized (ErrorHandlingManager.class) {
                if (instance == null) {
                    instance = new ErrorHandlingManager();
                }
            }
        }
        return instance;
    }

    /**
     * Initialize error handling system
     */
    private void initializeErrorHandling() {
        logger.info("Initializing Advanced Error Handling System");

        // Setup default error classifications
        setupDefaultErrorClassifications();

        // Register default recovery strategies
        registerDefaultRecoveryStrategies();

        // Initialize circuit breakers for critical services
        initializeCircuitBreakers();

        logger.info("Error Handling System initialized successfully");
    }

    /**
     * Setup default error classifications
     */
    private void setupDefaultErrorClassifications() {
        // Network-related errors - Retryable
        classifyError(java.net.SocketTimeoutException.class,
                ErrorClassification.Type.TRANSIENT, ErrorSeverity.MEDIUM, "Network timeout");
        classifyError(java.net.ConnectException.class,
                ErrorClassification.Type.TRANSIENT, ErrorSeverity.MEDIUM, "Connection failed");
        classifyError(java.net.SocketException.class,
                ErrorClassification.Type.TRANSIENT, ErrorSeverity.MEDIUM, "Socket error");

        // HTTP client errors - Some retryable, some not
        classifyError(org.apache.http.conn.ConnectTimeoutException.class,
                ErrorClassification.Type.TRANSIENT, ErrorSeverity.MEDIUM, "HTTP connect timeout");
        classifyError(org.apache.http.conn.HttpHostConnectException.class,
                ErrorClassification.Type.TRANSIENT, ErrorSeverity.HIGH, "HTTP host unreachable");

        // Application errors - Usually not retryable
        classifyError(IllegalArgumentException.class,
                ErrorClassification.Type.PERMANENT, ErrorSeverity.LOW, "Invalid argument");
        classifyError(NullPointerException.class,
                ErrorClassification.Type.PERMANENT, ErrorSeverity.HIGH, "Null pointer");

        // Configuration errors - Not retryable
        classifyError(EnhancedConfigManager.ConfigurationException.class,
                ErrorClassification.Type.PERMANENT, ErrorSeverity.CRITICAL, "Configuration error");

        // Authentication errors - May need refresh
        classifyError(AuthenticationManager.AuthenticationException.class,
                ErrorClassification.Type.RECOVERABLE, ErrorSeverity.MEDIUM, "Authentication failed");

        logger.info("Initialized {} error classifications", errorClassifications.size());
    }

    /**
     * Register default recovery strategies
     */
    private void registerDefaultRecoveryStrategies() {
        // Authentication refresh strategy
        registerRecoveryStrategy("auth_refresh", new AuthenticationRefreshStrategy());

        // Configuration reload strategy
        registerRecoveryStrategy("config_reload", new ConfigurationReloadStrategy());

        // Connection reset strategy
        registerRecoveryStrategy("connection_reset", new ConnectionResetStrategy());

        // Fallback to alternative endpoint strategy
        registerRecoveryStrategy("endpoint_fallback", new EndpointFallbackStrategy());

        logger.info("Registered {} recovery strategies", recoveryStrategies.size());
    }

    /**
     * Initialize circuit breakers for critical services
     */
    private void initializeCircuitBreakers() {
        boolean circuitBreakerEnabled = configManager.getProperty("circuit.breaker.enabled", Boolean.class, false);

        if (circuitBreakerEnabled) {
            // Main API circuit breaker
            createCircuitBreaker("main_api",
                    configManager.getProperty("circuit.breaker.failure.threshold", Integer.class, 5),
                    configManager.getProperty("circuit.breaker.recovery.timeout.ms", Long.class, 60000L));

            // Authentication service circuit breaker
            createCircuitBreaker("auth_service", 3, 30000L);

            // External services circuit breakers
            createCircuitBreaker("external_api", 10, 120000L);

            logger.info("Initialized {} circuit breakers", circuitBreakers.size());
        }
    }

    /**
     * Execute operation with comprehensive error handling
     */
    public <T> T executeWithErrorHandling(String operationName, Supplier<T> operation) {
        return executeWithErrorHandling(operationName, operation, null);
    }

    /**
     * Execute operation with error handling and recovery
     */
    public <T> T executeWithErrorHandling(String operationName, Supplier<T> operation,
                                          RecoveryStrategy customRecovery) {

        Instant startTime = Instant.now();
        String correlationId = getCurrentCorrelationId();

        // Check circuit breaker
        CircuitBreaker circuitBreaker = circuitBreakers.get(operationName);
        if (circuitBreaker != null && !circuitBreaker.canExecute()) {
            throw new CircuitBreakerOpenException("Circuit breaker is open for operation: " + operationName);
        }

        try {
            logger.debug("Executing operation '{}' with correlation ID: {}", operationName, correlationId);

            T result = operation.get();

            // Record success
            recordSuccess(operationName, Duration.between(startTime, Instant.now()));
            if (circuitBreaker != null) {
                circuitBreaker.recordSuccess();
            }

            return result;

        } catch (Exception e) {
            Duration executionTime = Duration.between(startTime, Instant.now());

            // Record error
            recordError(operationName, e, executionTime);
            if (circuitBreaker != null) {
                circuitBreaker.recordFailure();
            }

            // Classify and handle error
            ErrorClassification classification = classifyException(e);
            logger.error("Operation '{}' failed with {}: {} (correlation: {})",
                    operationName, classification.type, e.getMessage(), correlationId);

            // Attempt recovery based on classification
            if (classification.type == ErrorClassification.Type.RECOVERABLE) {
                try {
                    T recoveredResult = attemptRecovery(operationName, operation, e, customRecovery);
                    if (recoveredResult != null) {
                        logger.info("Successfully recovered from error in operation '{}'", operationName);
                        return recoveredResult;
                    }
                } catch (Exception recoveryException) {
                    logger.warn("Recovery failed for operation '{}': {}", operationName, recoveryException.getMessage());
                    // Continue with original exception
                }
            }

            // Enhanced exception with context
            throw new EnhancedException(
                    String.format("Operation '%s' failed after %dms", operationName, executionTime.toMillis()),
                    e, operationName, correlationId, classification);
        }
    }

    /**
     * Attempt recovery using available strategies
     */
    private <T> T attemptRecovery(String operationName, Supplier<T> operation,
                                  Exception originalException, RecoveryStrategy customRecovery) throws Exception {

        // Try custom recovery strategy first
        if (customRecovery != null) {
            logger.info("Attempting custom recovery for operation: {}", operationName);
            if (customRecovery.canRecover(originalException)) {
                customRecovery.recover(originalException);
                return operation.get(); // Retry after recovery
            }
        }

        // Try registered recovery strategies
        for (RecoveryStrategy strategy : recoveryStrategies.values()) {
            if (strategy.canRecover(originalException)) {
                logger.info("Attempting recovery with strategy: {} for operation: {}",
                        strategy.getClass().getSimpleName(), operationName);
                try {
                    strategy.recover(originalException);
                    return operation.get(); // Retry after recovery
                } catch (Exception recoveryException) {
                    logger.warn("Recovery strategy failed: {}", recoveryException.getMessage());
                    // Continue to next strategy
                }
            }
        }

        return null; // No successful recovery
    }

    /**
     * Classify exception based on registered classifications
     */
    private ErrorClassification classifyException(Exception exception) {
        // Direct class match
        ErrorClassification classification = errorClassifications.get(exception.getClass());
        if (classification != null) {
            return classification;
        }

        // Check inheritance hierarchy
        for (Map.Entry<Class<? extends Exception>, ErrorClassification> entry : errorClassifications.entrySet()) {
            if (entry.getKey().isAssignableFrom(exception.getClass())) {
                return entry.getValue();
            }
        }

        // Check cause exception
        if (exception.getCause() instanceof Exception) {
            return classifyException((Exception) exception.getCause());
        }

        // Default classification for unknown exceptions
        return new ErrorClassification(ErrorClassification.Type.UNKNOWN, ErrorSeverity.MEDIUM,
                "Unclassified error");
    }

    /**
     * Record successful operation
     */
    private void recordSuccess(String operationName, Duration executionTime) {
        ErrorStatistics stats = errorStats.computeIfAbsent(operationName, k -> new ErrorStatistics());
        stats.recordSuccess(executionTime);

        logger.debug("Recorded success for operation '{}' in {}ms", operationName, executionTime.toMillis());
    }

    /**
     * Record failed operation
     */
    private void recordError(String operationName, Exception exception, Duration executionTime) {
        ErrorStatistics stats = errorStats.computeIfAbsent(operationName, k -> new ErrorStatistics());
        stats.recordError(exception, executionTime);

        logger.debug("Recorded error for operation '{}': {}", operationName, exception.getClass().getSimpleName());
    }

    /**
     * Create circuit breaker for operation
     */
    public void createCircuitBreaker(String operationName, int failureThreshold, long recoveryTimeoutMs) {
        CircuitBreaker circuitBreaker = new CircuitBreaker(operationName, failureThreshold, recoveryTimeoutMs);
        circuitBreakers.put(operationName, circuitBreaker);
        logger.info("Created circuit breaker for '{}': threshold={}, timeout={}ms",
                operationName, failureThreshold, recoveryTimeoutMs);
    }

    /**
     * Register error classification
     */
    public void classifyError(Class<? extends Exception> exceptionClass,
                              ErrorClassification.Type type, ErrorSeverity severity, String description) {
        ErrorClassification classification = new ErrorClassification(type, severity, description);
        errorClassifications.put(exceptionClass, classification);
        logger.debug("Classified error: {} -> {}", exceptionClass.getSimpleName(), classification);
    }

    /**
     * Register recovery strategy
     */
    public void registerRecoveryStrategy(String name, RecoveryStrategy strategy) {
        recoveryStrategies.put(name, strategy);
        logger.debug("Registered recovery strategy: {}", name);
    }

    /**
     * Get error statistics for operation
     */
    public ErrorStatistics getErrorStatistics(String operationName) {
        return errorStats.get(operationName);
    }

    /**
     * Get all error statistics
     */
    public Map<String, ErrorStatistics> getAllErrorStatistics() {
        return new HashMap<>(errorStats);
    }

    /**
     * Get circuit breaker status
     */
    public CircuitBreakerStatus getCircuitBreakerStatus(String operationName) {
        CircuitBreaker cb = circuitBreakers.get(operationName);
        return cb != null ? cb.getStatus() : null;
    }

    /**
     * Get current correlation ID from thread context
     */
    private String getCurrentCorrelationId() {
        try {
            return RequestSpecFactory.getCorrelationId();
        } catch (Exception e) {
            return "UNKNOWN-" + System.currentTimeMillis();
        }
    }

    // Supporting classes and interfaces

    /**
     * Error Classification
     */
    public static class ErrorClassification {
        public enum Type {
            TRANSIENT,    // Temporary error, retry may succeed
            PERMANENT,    // Permanent error, retry won't help
            RECOVERABLE,  // Error that can be recovered from
            UNKNOWN       // Unknown error type
        }

        public final Type type;
        public final ErrorSeverity severity;
        public final String description;

        public ErrorClassification(Type type, ErrorSeverity severity, String description) {
            this.type = type;
            this.severity = severity;
            this.description = description;
        }

        @Override
        public String toString() {
            return String.format("ErrorClassification{type=%s, severity=%s, desc='%s'}",
                    type, severity, description);
        }
    }

    /**
     * Error Severity Levels
     */
    public enum ErrorSeverity {
        LOW, MEDIUM, HIGH, CRITICAL
    }

    /**
     * Recovery Strategy Interface
     */
    public interface RecoveryStrategy {
        boolean canRecover(Exception exception);
        void recover(Exception exception) throws Exception;
    }

    /**
     * Circuit Breaker Implementation
     */
    public static class CircuitBreaker {
        private enum State { CLOSED, OPEN, HALF_OPEN }

        private final String name;
        private final int failureThreshold;
        private final long recoveryTimeoutMs;

        private volatile State state = State.CLOSED;
        private final AtomicInteger failureCount = new AtomicInteger(0);
        private final AtomicInteger successCount = new AtomicInteger(0);
        private volatile long lastFailureTime = 0;

        public CircuitBreaker(String name, int failureThreshold, long recoveryTimeoutMs) {
            this.name = name;
            this.failureThreshold = failureThreshold;
            this.recoveryTimeoutMs = recoveryTimeoutMs;
        }

        public boolean canExecute() {
            if (state == State.CLOSED) {
                return true;
            }

            if (state == State.OPEN) {
                if (System.currentTimeMillis() - lastFailureTime > recoveryTimeoutMs) {
                    state = State.HALF_OPEN;
                    logger.info("Circuit breaker '{}' moved to HALF_OPEN state", name);
                    return true;
                }
                return false;
            }

            // HALF_OPEN state - allow limited requests
            return true;
        }

        public void recordSuccess() {
            successCount.incrementAndGet();

            if (state == State.HALF_OPEN) {
                state = State.CLOSED;
                failureCount.set(0);
                logger.info("Circuit breaker '{}' moved to CLOSED state after successful recovery", name);
            }
        }

        public void recordFailure() {
            int failures = failureCount.incrementAndGet();
            lastFailureTime = System.currentTimeMillis();

            if (failures >= failureThreshold && state != State.OPEN) {
                state = State.OPEN;
                logger.warn("Circuit breaker '{}' opened after {} failures", name, failures);
            }
        }

        public CircuitBreakerStatus getStatus() {
            return new CircuitBreakerStatus(name, state.name(), failureCount.get(),
                    successCount.get(), lastFailureTime);
        }
    }

    /**
     * Circuit Breaker Status
     */
    public static class CircuitBreakerStatus {
        public final String name;
        public final String state;
        public final int failureCount;
        public final int successCount;
        public final long lastFailureTime;

        public CircuitBreakerStatus(String name, String state, int failureCount,
                                    int successCount, long lastFailureTime) {
            this.name = name;
            this.state = state;
            this.failureCount = failureCount;
            this.successCount = successCount;
            this.lastFailureTime = lastFailureTime;
        }

        @Override
        public String toString() {
            return String.format("CircuitBreaker{name='%s', state=%s, failures=%d, successes=%d}",
                    name, state, failureCount, successCount);
        }
    }

    /**
     * Error Statistics
     */
    public static class ErrorStatistics {
        private final AtomicLong totalRequests = new AtomicLong(0);
        private final AtomicLong successfulRequests = new AtomicLong(0);
        private final AtomicLong failedRequests = new AtomicLong(0);
        private final ConcurrentHashMap<String, AtomicInteger> errorCounts = new ConcurrentHashMap<>();
        private final AtomicLong totalExecutionTime = new AtomicLong(0);
        private final AtomicLong maxExecutionTime = new AtomicLong(0);
        private final AtomicLong minExecutionTime = new AtomicLong(Long.MAX_VALUE);

        public void recordSuccess(Duration executionTime) {
            totalRequests.incrementAndGet();
            successfulRequests.incrementAndGet();
            updateExecutionTime(executionTime);
        }

        public void recordError(Exception exception, Duration executionTime) {
            totalRequests.incrementAndGet();
            failedRequests.incrementAndGet();
            updateExecutionTime(executionTime);

            String errorType = exception.getClass().getSimpleName();
            errorCounts.computeIfAbsent(errorType, k -> new AtomicInteger(0)).incrementAndGet();
        }

        private void updateExecutionTime(Duration executionTime) {
            long timeMs = executionTime.toMillis();
            totalExecutionTime.addAndGet(timeMs);

            // Update max time
            long currentMax = maxExecutionTime.get();
            while (timeMs > currentMax) {
                if (maxExecutionTime.compareAndSet(currentMax, timeMs)) {
                    break;
                }
                currentMax = maxExecutionTime.get();
            }

            // Update min time
            long currentMin = minExecutionTime.get();
            while (timeMs < currentMin) {
                if (minExecutionTime.compareAndSet(currentMin, timeMs)) {
                    break;
                }
                currentMin = minExecutionTime.get();
            }
        }

        public double getSuccessRate() {
            long total = totalRequests.get();
            return total > 0 ? (double) successfulRequests.get() / total * 100.0 : 0.0;
        }

        public double getFailureRate() {
            long total = totalRequests.get();
            return total > 0 ? (double) failedRequests.get() / total * 100.0 : 0.0;
        }

        public double getAverageExecutionTime() {
            long total = totalRequests.get();
            return total > 0 ? (double) totalExecutionTime.get() / total : 0.0;
        }

        public Map<String, Integer> getErrorBreakdown() {
            Map<String, Integer> breakdown = new HashMap<>();
            errorCounts.forEach((key, value) -> breakdown.put(key, value.get()));
            return breakdown;
        }

        @Override
        public String toString() {
            return String.format("ErrorStats{total=%d, success=%.1f%%, failure=%.1f%%, avgTime=%.1fms}",
                    totalRequests.get(), getSuccessRate(), getFailureRate(), getAverageExecutionTime());
        }
    }

    /**
     * Enhanced Exception with rich context
     */
    public static class EnhancedException extends RuntimeException {
        private final String operationName;
        private final String correlationId;
        private final ErrorClassification classification;
        private final long timestamp;

        public EnhancedException(String message, Throwable cause, String operationName,
                                 String correlationId, ErrorClassification classification) {
            super(message, cause);
            this.operationName = operationName;
            this.correlationId = correlationId;
            this.classification = classification;
            this.timestamp = System.currentTimeMillis();
        }

        public String getOperationName() { return operationName; }
        public String getCorrelationId() { return correlationId; }
        public ErrorClassification getClassification() { return classification; }
        public long getTimestamp() { return timestamp; }

        @Override
        public String toString() {
            return String.format("EnhancedException{operation='%s', correlation='%s', classification=%s, message='%s'}",
                    operationName, correlationId, classification.type, getMessage());
        }
    }

    /**
     * Circuit Breaker Open Exception
     */
    public static class CircuitBreakerOpenException extends RuntimeException {
        public CircuitBreakerOpenException(String message) {
            super(message);
        }
    }

    // Default Recovery Strategies

    /**
     * Authentication Refresh Recovery Strategy
     */
    private static class AuthenticationRefreshStrategy implements RecoveryStrategy {
        @Override
        public boolean canRecover(Exception exception) {
            return exception instanceof AuthenticationManager.AuthenticationException ||
                   (exception.getMessage() != null &&
                    (exception.getMessage().contains("401") || exception.getMessage().contains("unauthorized")));
        }

        @Override
        public void recover(Exception exception) throws Exception {
            AuthenticationManager authManager = AuthenticationManager.getInstance();
            authManager.forceRefresh();

            // Add delay to allow authentication to settle
            Thread.sleep(1000);
        }
    }

    /**
     * Configuration Reload Recovery Strategy
     */
    private static class ConfigurationReloadStrategy implements RecoveryStrategy {
        @Override
        public boolean canRecover(Exception exception) {
            return exception instanceof EnhancedConfigManager.ConfigurationException;
        }

        @Override
        public void recover(Exception exception) throws Exception {
            EnhancedConfigManager configManager = EnhancedConfigManager.getInstance();
            configManager.clearCache();

            // Force re-initialization of cached values
            RequestSpecFactory.refreshCache();
        }
    }

    /**
     * Connection Reset Recovery Strategy
     */
    private static class ConnectionResetStrategy implements RecoveryStrategy {
        @Override
        public boolean canRecover(Exception exception) {
            return exception instanceof java.io.IOException;
        }

        @Override
        public void recover(Exception exception) throws Exception {
            // Reset request specifications to force new connections
            RequestSpecFactory.resetRequestSpec();
            RequestSpecFactory.resetResponseSpec();

            // Add jitter delay to avoid thundering herd
            long delay = 1000 + ThreadLocalRandom.current().nextLong(2000);
            Thread.sleep(delay);
        }
    }

    /**
     * Endpoint Fallback Recovery Strategy
     */
    private static class EndpointFallbackStrategy implements RecoveryStrategy {
        @Override
        public boolean canRecover(Exception exception) {
            // This would check if fallback endpoints are configured
            return EnhancedConfigManager.getInstance().getProperty("api.fallback.enabled", Boolean.class, false);
        }

        @Override
        public void recover(Exception exception) throws Exception {
            // Implementation would switch to fallback endpoint
            // This is a placeholder for the actual fallback logic
            EnhancedConfigManager config = EnhancedConfigManager.getInstance();
            String fallbackUrl = config.getProperty("api.fallback.url", String.class, null);

            if (fallbackUrl != null) {
                config.setRuntimeProperty("api.base.url", fallbackUrl);
                RequestSpecFactory.refreshCache();
            } else {
                throw new Exception("No fallback endpoint configured");
            }
        }
    }
}