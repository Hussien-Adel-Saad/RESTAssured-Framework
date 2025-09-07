package com.api.utils;

import io.restassured.response.Response;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Intelligent retry manager with exponential backoff and jitter.
 * Supports configurable retry conditions and failure analysis.
 * Thread-safe design suitable for parallel test execution.
 */
public class RetryManager {

    private static final Logger logger = LogManager.getLogger(RetryManager.class);
    private static volatile RetryManager instance;

    private final ConfigManager configManager;
    private final int maxAttempts;
    private final long baseDelayMs;
    private final long maxDelayMs;
    private final double backoffMultiplier;
    private final double jitterFactor;
    private final Set<Integer> retryableStatusCodes;
    private final Set<Class<? extends Exception>> retryableExceptions;

    private RetryManager() {
        this.configManager = ConfigManager.getInstance();
        this.maxAttempts = configManager.getIntProperty("retry.max.attempts", 3);
        this.baseDelayMs = configManager.getLongProperty("retry.base.delay.ms", 1000);
        this.maxDelayMs = configManager.getLongProperty("retry.max.delay.ms", 30000);
        this.backoffMultiplier = configManager.getDoubleProperty("retry.backoff.multiplier", 2.0);
        this.jitterFactor = configManager.getDoubleProperty("retry.jitter.factor", 0.1);

        // Default retryable HTTP status codes (server errors and rate limiting)
        this.retryableStatusCodes = new HashSet<>(Arrays.asList(
                408, // Request Timeout
                429, // Too Many Requests
                500, // Internal Server Error
                502, // Bad Gateway
                503, // Service Unavailable
                504, // Gateway Timeout
                507, // Insufficient Storage
                509  // Bandwidth Limit Exceeded
        ));

        // Default retryable exceptions (network/connection issues)
        this.retryableExceptions = new HashSet<>(Arrays.asList(
                java.net.SocketTimeoutException.class,
                java.net.ConnectException.class,
                java.net.SocketException.class,
                java.io.IOException.class,
                org.apache.http.conn.ConnectTimeoutException.class,
                org.apache.http.conn.HttpHostConnectException.class
        ));

        logger.info("RetryManager initialized - maxAttempts: {}, baseDelay: {}ms, maxDelay: {}ms",
                maxAttempts, baseDelayMs, maxDelayMs);
    }

    /**
     * Thread-safe singleton instance
     */
    public static RetryManager getInstance() {
        if (instance == null) {
            synchronized (RetryManager.class) {
                if (instance == null) {
                    instance = new RetryManager();
                }
            }
        }
        return instance;
    }

    /**
     * Execute operation with retry logic
     */
    public <T> T executeWithRetry(Supplier<T> operation) {
        return executeWithRetry(operation, this::shouldRetry);
    }

    /**
     * Execute operation with custom retry condition
     */
    public <T> T executeWithRetry(Supplier<T> operation, RetryCondition<T> retryCondition) {
        Exception lastException = null;
        T lastResult = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                logger.debug("Executing operation, attempt {} of {}", attempt, maxAttempts);

                T result = operation.get();
                lastResult = result;

                // Check if result indicates retry is needed
                if (!retryCondition.shouldRetry(result, null, attempt)) {
                    logger.debug("Operation successful on attempt {}", attempt);
                    return result;
                }

                logger.warn("Operation requires retry on attempt {} due to result condition", attempt);

            } catch (Exception e) {
                lastException = e;
                logger.warn("Operation failed on attempt {} with exception: {}", attempt, e.getMessage());

                // Check if exception indicates retry is needed
                if (!retryCondition.shouldRetry(null, e, attempt)) {
                    logger.error("Exception is not retryable, throwing immediately", e);
                    throw new RetryException("Operation failed with non-retryable exception", e);
                }
            }

            // Don't delay after the last attempt
            if (attempt < maxAttempts) {
                long delay = calculateDelay(attempt);
                logger.info("Retrying in {}ms (attempt {} of {})", delay, attempt + 1, maxAttempts);

                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RetryException("Retry interrupted", ie);
                }
            }
        }

        // All attempts exhausted
        String errorMsg = String.format("Operation failed after %d attempts", maxAttempts);

        if (lastException != null) {
            throw new RetryException(errorMsg, lastException);
        } else {
            throw new RetryException(errorMsg + " - last result did not meet success criteria");
        }
    }

    /**
     * Calculate delay with exponential backoff and jitter
     */
    private long calculateDelay(int attempt) {
        // Exponential backoff: delay = baseDelay * (multiplier ^ (attempt - 1))
        long delay = (long) (baseDelayMs * Math.pow(backoffMultiplier, attempt - 1));

        // Apply maximum delay cap
        delay = Math.min(delay, maxDelayMs);

        // Add jitter to prevent thundering herd
        if (jitterFactor > 0) {
            double jitter = ThreadLocalRandom.current().nextDouble(-jitterFactor, jitterFactor);
            delay = (long) (delay * (1 + jitter));
        }

        return Math.max(delay, 0); // Ensure non-negative
    }

    /**
     * Default retry condition for HTTP responses
     */
    private boolean shouldRetry(Object result, Exception exception, int attempt) {
        // Check exception-based retry
        if (exception != null) {
            return isRetryableException(exception);
        }

        // Check response-based retry
        if (result instanceof Response) {
            Response response = (Response) result;
            return isRetryableStatusCode(response.getStatusCode());
        }

        // Default: don't retry if we can't determine
        return false;
    }

    /**
     * Check if exception is retryable
     */
    private boolean isRetryableException(Exception exception) {
        // Check direct class match
        if (retryableExceptions.contains(exception.getClass())) {
            return true;
        }

        // Check inheritance hierarchy
        for (Class<? extends Exception> retryableClass : retryableExceptions) {
            if (retryableClass.isAssignableFrom(exception.getClass())) {
                return true;
            }
        }

        // Check cause if present
        if (exception.getCause() instanceof Exception) {
            return isRetryableException((Exception) exception.getCause());
        }

        return false;
    }

    /**
     * Check if HTTP status code is retryable
     */
    private boolean isRetryableStatusCode(int statusCode) {
        return retryableStatusCodes.contains(statusCode);
    }

    /**
     * Functional interface for custom retry conditions
     */
    @FunctionalInterface
    public interface RetryCondition<T> {
        boolean shouldRetry(T result, Exception exception, int attempt);
    }

    /**
     * Builder for creating custom retry conditions
     */
    public static class RetryConditionBuilder<T> {
        private RetryCondition<T> condition;

        public static <T> RetryConditionBuilder<T> create() {
            return new RetryConditionBuilder<>();
        }

        public RetryConditionBuilder<T> onStatusCodes(Integer... statusCodes) {
            RetryCondition<T> statusCondition = (result, exception, attempt) -> {
                if (result instanceof Response) {
                    Response response = (Response) result;
                    return Arrays.asList(statusCodes).contains(response.getStatusCode());
                }
                return false;
            };

            this.condition = combineConditions(this.condition, statusCondition);
            return this;
        }

        public RetryConditionBuilder<T> onExceptions(Class<? extends Exception>... exceptionClasses) {
            RetryCondition<T> exceptionCondition = (result, exception, attempt) -> {
                if (exception != null) {
                    for (Class<? extends Exception> exClass : exceptionClasses) {
                        if (exClass.isAssignableFrom(exception.getClass())) {
                            return true;
                        }
                    }
                }
                return false;
            };

            this.condition = combineConditions(this.condition, exceptionCondition);
            return this;
        }

        public RetryConditionBuilder<T> onCustomCondition(RetryCondition<T> customCondition) {
            this.condition = combineConditions(this.condition, customCondition);
            return this;
        }

        public RetryConditionBuilder<T> maxAttempts(int maxAttempts) {
            RetryCondition<T> attemptCondition = (result, exception, attempt) -> attempt <= maxAttempts;
            this.condition = combineConditions(this.condition, attemptCondition, true); // AND logic for max attempts
            return this;
        }

        public RetryCondition<T> build() {
            return this.condition != null ? this.condition : (r, e, a) -> false;
        }

        private RetryCondition<T> combineConditions(RetryCondition<T> existing, RetryCondition<T> newCondition) {
            return combineConditions(existing, newCondition, false); // Default OR logic
        }

        private RetryCondition<T> combineConditions(RetryCondition<T> existing, RetryCondition<T> newCondition, boolean useAnd) {
            if (existing == null) {
                return newCondition;
            }

            return (result, exception, attempt) -> {
                if (useAnd) {
                    return existing.shouldRetry(result, exception, attempt) && newCondition.shouldRetry(result, exception, attempt);
                } else {
                    return existing.shouldRetry(result, exception, attempt) || newCondition.shouldRetry(result, exception, attempt);
                }
            };
        }
    }

    /**
     * Retry-specific exception
     */
    public static class RetryException extends RuntimeException {
        private final int attemptsMade;

        public RetryException(String message) {
            super(message);
            this.attemptsMade = 0;
        }

        public RetryException(String message, Throwable cause) {
            super(message, cause);
            this.attemptsMade = 0;
        }

        public RetryException(String message, Throwable cause, int attemptsMade) {
            super(message, cause);
            this.attemptsMade = attemptsMade;
        }

        public int getAttemptsMade() {
            return attemptsMade;
        }
    }

    // Utility methods for common retry patterns

    /**
     * Create retry condition for HTTP status codes only
     */
    public static RetryCondition<Response> forStatusCodes(Integer... statusCodes) {
        return RetryConditionBuilder.<Response>create()
                .onStatusCodes(statusCodes)
                .build();
    }

    /**
     * Create retry condition for exceptions only
     */
    public static <T> RetryCondition<T> forExceptions(Class<? extends Exception>... exceptionClasses) {
        return RetryConditionBuilder.<T>create()
                .onExceptions(exceptionClasses)
                .build();
    }

    /**
     * Create retry condition combining status codes and exceptions
     */
    public static RetryCondition<Response> forStatusCodesAndExceptions(
            Integer[] statusCodes, Class<? extends Exception>[] exceptionClasses) {
        return RetryConditionBuilder.<Response>create()
                .onStatusCodes(statusCodes)
                .onExceptions(exceptionClasses)
                .build();
    }

    // Configuration getters for monitoring/debugging

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public long getBaseDelayMs() {
        return baseDelayMs;
    }

    public long getMaxDelayMs() {
        return maxDelayMs;
    }

    public double getBackoffMultiplier() {
        return backoffMultiplier;
    }

    public Set<Integer> getRetryableStatusCodes() {
        return new HashSet<>(retryableStatusCodes);
    }

    public Set<Class<? extends Exception>> getRetryableExceptions() {
        return new HashSet<>(retryableExceptions);
    }
}