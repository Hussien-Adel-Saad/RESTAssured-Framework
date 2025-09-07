package com.api.filters;

import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Filter to collect performance metrics for HTTP requests.
 */
public class MetricsFilter implements Filter {

    private static final Logger metricsLogger = LogManager.getLogger("PERFORMANCE_METRICS");
    private static final Logger logger = LogManager.getLogger(MetricsFilter.class);

    // Metrics storage
    private static final ConcurrentHashMap<String, AtomicInteger> requestCounts = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, AtomicLong> responseTimes = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, AtomicInteger> statusCounts = new ConcurrentHashMap<>();

    @Override
    public Response filter(FilterableRequestSpecification requestSpec,
                           FilterableResponseSpecification responseSpec,
                           FilterContext ctx) {

        String endpoint = requestSpec.getMethod() + " " + extractPath(requestSpec.getURI());
        Instant startTime = Instant.now();

        try {
            Response response = ctx.next(requestSpec, responseSpec);

            // Calculate metrics
            long responseTimeMs = Duration.between(startTime, Instant.now()).toMillis();

            // Update metrics
            updateMetrics(endpoint, response.getStatusCode(), responseTimeMs);

            // Log individual request metrics if enabled
            if (Boolean.parseBoolean(System.getProperty("performance.response.time.logging", "true"))) {
                logRequestMetrics(endpoint, response.getStatusCode(), responseTimeMs);
            }

            return response;

        } catch (Exception e) {
            long responseTimeMs = Duration.between(startTime, Instant.now()).toMillis();
            updateErrorMetrics(endpoint, responseTimeMs);
            throw e;
        }
    }

    private String extractPath(String uri) {
        try {
            // Extract path from URI, removing query parameters
            int queryStart = uri.indexOf('?');
            String path = queryStart > 0 ? uri.substring(0, queryStart) : uri;

            // Remove protocol and host for cleaner metrics
            int pathStart = path.indexOf('/', 8); // Skip "https://"
            return pathStart > 0 ? path.substring(pathStart) : path;

        } catch (Exception e) {
            return uri; // Fallback to full URI if extraction fails
        }
    }

    private void updateMetrics(String endpoint, int statusCode, long responseTimeMs) {
        // Update request count
        requestCounts.computeIfAbsent(endpoint, k -> new AtomicInteger(0)).incrementAndGet();

        // Update response time (store total for average calculation)
        responseTimes.computeIfAbsent(endpoint, k -> new AtomicLong(0)).addAndGet(responseTimeMs);

        // Update status code count
        statusCounts.computeIfAbsent(statusCode, k -> new AtomicInteger(0)).incrementAndGet();
    }

    private void updateErrorMetrics(String endpoint, long responseTimeMs) {
        requestCounts.computeIfAbsent(endpoint, k -> new AtomicInteger(0)).incrementAndGet();
        responseTimes.computeIfAbsent(endpoint, k -> new AtomicLong(0)).addAndGet(responseTimeMs);
        statusCounts.computeIfAbsent(-1, k -> new AtomicInteger(0)).incrementAndGet(); // -1 for errors
    }

    private void logRequestMetrics(String endpoint, int statusCode, long responseTimeMs) {
        metricsLogger.info("REQUEST_METRIC: endpoint='{}', status={}, responseTime={}ms",
                endpoint, statusCode, responseTimeMs);
    }

    /**
     * Get current metrics summary
     */
    public static String getMetricsSummary() {
        StringBuilder summary = new StringBuilder();
        summary.append("=== API Performance Metrics ===\n");

        // Request counts by endpoint
        summary.append("Request Counts by Endpoint:\n");
        requestCounts.forEach((endpoint, count) -> {
            long totalTime = responseTimes.getOrDefault(endpoint, new AtomicLong(0)).get();
            long avgTime = count.get() > 0 ? totalTime / count.get() : 0;
            summary.append(String.format("  %s: %d requests, avg %dms\n", endpoint, count.get(), avgTime));
        });

        // Status code distribution
        summary.append("\nStatus Code Distribution:\n");
        statusCounts.forEach((status, count) -> {
            String statusText = status == -1 ? "ERROR" : String.valueOf(status);
            summary.append(String.format("  %s: %d\n", statusText, count.get()));
        });

        return summary.toString();
    }

    /**
     * Reset all metrics (useful for test isolation)
     */
    public static void resetMetrics() {
        requestCounts.clear();
        responseTimes.clear();
        statusCounts.clear();
        logger.info("Performance metrics reset");
    }
}