package com.api.listeners;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

/**
 * Retry analyzer for flaky tests.
 * Automatically retries failed tests based on configured conditions.
 */
public class RetryAnalyzer implements IRetryAnalyzer {

    private static final Logger logger = LogManager.getLogger(RetryAnalyzer.class);

    private int retryCount = 0;
    private final int maxRetryCount;

    public RetryAnalyzer() {
        this.maxRetryCount = Integer.parseInt(System.getProperty("test.retry.count", "1"));
    }

    @Override
    public boolean retry(ITestResult result) {
        if (retryCount < maxRetryCount) {
            retryCount++;

            logger.warn("RETRYING TEST: {} - {} (Attempt {} of {})",
                    result.getTestClass().getName(),
                    result.getMethod().getMethodName(),
                    retryCount + 1,
                    maxRetryCount + 1);

            return true;
        }

        logger.error("TEST EXHAUSTED RETRIES: {} - {} (Failed after {} attempts)",
                result.getTestClass().getName(),
                result.getMethod().getMethodName(),
                maxRetryCount + 1);

        return false;
    }
}