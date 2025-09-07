package com.api.filters;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import io.qameta.allure.Allure;
import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;

public class AllureRestAssuredFilter implements Filter {

    private static final ObjectWriter prettyPrinter = new ObjectMapper().writerWithDefaultPrettyPrinter();

    @Override
    public Response filter(FilterableRequestSpecification requestSpec,
                           FilterableResponseSpecification responseSpec,
                           FilterContext ctx) {

        // Capture request
        String requestBody = prettyPrint(requestSpec.getBody());
        String requestHtml = buildHtml("Request", requestSpec.getMethod(), requestSpec.getURI(),
                requestSpec.getHeaders().toString(),
                requestSpec.getQueryParams().toString(),
                requestSpec.getPathParams().toString(),
                requestBody, "#2E86C1");

        Allure.addAttachment("Request [" + requestSpec.getMethod() + "]", "text/html", requestHtml, ".html");

        // Execute request
        Response response = ctx.next(requestSpec, responseSpec);

        // Capture response
        String responseBody = prettyPrint(response.getBody().asString());
        String color = response.getStatusCode() >= 400 ? "#C0392B" : "#27AE60"; // Red for errors, green for success
        String responseHtml = buildHtml("Response", String.valueOf(response.getStatusCode()), response.getStatusLine(),
                response.getHeaders().toString(), "", "", responseBody, color);

        Allure.addAttachment("Response [" + response.getStatusCode() + "]", "text/html", responseHtml, ".html");

        return response;
    }

    private String buildHtml(String title, String methodOrStatus, String urlOrStatusLine,
                             String headers, String queryParams, String pathParams, String body, String color) {
        return "<html><body style='font-family:Arial,sans-serif;font-size:12px;'>"
               + "<details open style='border:1px solid " + color + ";padding:10px;margin-bottom:10px;'>"
               + "<summary style='font-weight:bold;color:" + color + ";'>" + title + ": " + methodOrStatus + " / " + urlOrStatusLine + "</summary>"
               + "<pre style='white-space:pre-wrap;word-wrap:break-word;'>"
               + (headers.isEmpty() ? "" : "Headers: " + headers + "\n")
               + (!queryParams.isEmpty() ? "QueryParams: " + queryParams + "\n" : "")
               + (!pathParams.isEmpty() ? "PathParams: " + pathParams + "\n" : "")
               + (body.isEmpty() ? "" : "Body:\n" + body)
               + "</pre></details></body></html>";
    }

    private String prettyPrint(String body) {
        if (body == null || body.isEmpty()) return "";
        try {
            Object json = new ObjectMapper().readValue(body, Object.class);
            return prettyPrinter.writeValueAsString(json);
        } catch (Exception e) {
            return body; // not JSON
        }
    }
}
