package com.api.filters;

import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;

import java.util.UUID;

/**
 * Filter to add correlation IDs to HTTP requests for better traceability.
 */
public class CorrelationFilter implements Filter {

    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";

    @Override
    public Response filter(FilterableRequestSpecification requestSpec,
                           FilterableResponseSpecification responseSpec,
                           FilterContext ctx) {

        // Add correlation ID header if not already present
        if (!requestSpec.getHeaders().hasHeaderWithName(CORRELATION_ID_HEADER)) {
            String correlationId = generateCorrelationId();
            requestSpec.header(CORRELATION_ID_HEADER, correlationId);
        }

        return ctx.next(requestSpec, responseSpec);
    }

    private String generateCorrelationId() {
        return "REQ-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}