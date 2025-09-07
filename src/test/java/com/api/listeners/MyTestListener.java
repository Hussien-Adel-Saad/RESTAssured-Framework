package com.api.listeners;

import com.api.base.BaseService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.testng.ITestListener;
import org.testng.ITestResult;

/**
 * Custom TestNG listener for enhanced logging and cleanup.
 */
public class MyTestListener implements ITestListener {

    private static final Logger logger = LogManager.getLogger(MyTestListener.class);

    @Override
    public void onTestSuccess(ITestResult result) {
        long duration = result.getEndMillis() - result.getStartMillis();
        logger.info("TEST PASSED: {} - {} (Duration: {}ms)",
                result.getTestClass().getName(),
                result.getMethod().getMethodName(),
                duration);

        BaseService.cleanup();
    }

    @Override
    public void onTestFailure(ITestResult result) {
        long duration = result.getEndMillis() - result.getStartMillis();
        logger.error("TEST FAILED: {} - {} (Duration: {}ms) | Error: {}",
                result.getTestClass().getName(),
                result.getMethod().getMethodName(),
                duration,
                result.getThrowable().getMessage());

        // Log stack trace
        logger.debug("Failure stack trace:", result.getThrowable());

        BaseService.cleanup();
    }

    @Override
    public void onTestSkipped(ITestResult result) {
        logger.warn("TEST SKIPPED: {} - {} | Reason: {}",
                result.getTestClass().getName(),
                result.getMethod().getMethodName(),
                result.getThrowable() != null ? result.getThrowable().getMessage() : "Unknown");

        BaseService.cleanup();
    }
}