package com.api.utils;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Centralized configuration manager with hierarchical property inheritance.
 * Supports environment-specific overrides and runtime configuration switching.
 * Thread-safe design with property caching for optimal performance.
 */
public class ConfigManager {

    private static final Logger logger = LogManager.getLogger(ConfigManager.class);
    private static volatile ConfigManager instance;

    // Property hierarchy: System Properties > Environment Variables > Environment Config > Base Config
    private final Properties baseProperties;
    private final Properties environmentProperties;
    private final ConcurrentHashMap<String, String> resolvedCache;

    private final String currentEnvironment;

    private ConfigManager() {
        super();
        this.resolvedCache = new ConcurrentHashMap<>();
        this.currentEnvironment = determineEnvironment();
        this.baseProperties = loadProperties("config/base.properties");
        this.environmentProperties = loadProperties("config/" + currentEnvironment + ".properties");

        validateConfiguration();
        logConfigurationSummary();
    }

    /**
     * Thread-safe singleton instance
     */
    public static ConfigManager getInstance() {
        if (instance == null) {
            synchronized (ConfigManager.class) {
                if (instance == null) {
                    instance = new ConfigManager();
                }
            }
        }
        return instance;
    }

    /**
     * Determine current environment from system properties or environment variables
     */
    private String determineEnvironment() {
        // Priority: System property > Environment variable > Maven profile > Default
        String env = System.getProperty("test.environment");
        if (env == null) {
            env = System.getenv("TEST_ENVIRONMENT");
        }
        if (env == null) {
            env = System.getProperty("maven.profile.active");
        }
        if (env == null) {
            env = "dev"; // Default environment
        }

        logger.info("Determined environment: {}", env);
        return env.toLowerCase();
    }

    /**
     * Load properties file with error handling
     */
    private Properties loadProperties(String resourcePath) {
        Properties props = new Properties();

        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            if (inputStream != null) {
                props.load(inputStream);
                logger.info("Loaded properties from: {} ({} properties)", resourcePath, props.size());
            } else {
                logger.warn("Properties file not found: {}", resourcePath);
            }
        } catch (IOException e) {
            logger.error("Failed to load properties from: {}", resourcePath, e);
        }

        return props;
    }

    /**
     * Get property value with hierarchical resolution
     * Priority: System Properties > Environment Variables > Environment Config > Base Config
     */
    public String getProperty(String key) {
        // Check cache first
        String cachedValue = resolvedCache.get(key);
        if (cachedValue != null) {
            return cachedValue;
        }

        String value = resolvePropertyValue(key);

        // Cache the resolved value
        if (value != null) {
            resolvedCache.put(key, value);
        }

        return value;
    }

    /**
     * Get property with default value
     */
    public String getProperty(String key, String defaultValue) {
        String value = getProperty(key);
        return value != null ? value : defaultValue;
    }

    /**
     * Get property as integer
     */
    public int getIntProperty(String key, int defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            try {
                return Integer.parseInt(value.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid integer value for property {}: {}. Using default: {}", key, value, defaultValue);
            }
        }
        return defaultValue;
    }

    /**
     * Get property as boolean
     */
    public boolean getBooleanProperty(String key, boolean defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            return Boolean.parseBoolean(value.trim());
        }
        return defaultValue;
    }

    /**
     * Get property as long
     */
    public long getLongProperty(String key, long defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            try {
                return Long.parseLong(value.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid long value for property {}: {}. Using default: {}", key, value, defaultValue);
            }
        }
        return defaultValue;
    }

    /**
     * Get property as double
     */
    public double getDoubleProperty(String key, double defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            try {
                return Double.parseDouble(value.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid double value for property {}: {}. Using default: {}", key, value, defaultValue);
            }
        }
        return defaultValue;
    }

    /**
     * Resolve property value following priority hierarchy
     */
    private String resolvePropertyValue(String key) {
        // 1. System Properties (highest priority)
        String value = System.getProperty(key);
        if (value != null) {
            logger.debug("Property {} resolved from System Properties: {}", key, value);
            return value;
        }

        // 2. Environment Variables (convert key format)
        String envKey = key.toUpperCase().replace('.', '_');
        value = System.getenv(envKey);
        if (value != null) {
            logger.debug("Property {} resolved from Environment Variable {}: {}", key, envKey, value);
            return value;
        }

        // 3. Environment-specific properties
        value = environmentProperties.getProperty(key);
        if (value != null) {
            logger.debug("Property {} resolved from {} environment config: {}", key, currentEnvironment, value);
            return value;
        }

        // 4. Base properties (lowest priority)
        value = baseProperties.getProperty(key);
        if (value != null) {
            logger.debug("Property {} resolved from base config: {}", key, value);
            return value;
        }

        logger.debug("Property {} not found in any configuration source", key);
        return null;
    }

    /**
     * Check if property exists
     */
    public boolean hasProperty(String key) {
        return getProperty(key) != null;
    }

    /**
     * Get current environment
     */
    public String getCurrentEnvironment() {
        return currentEnvironment;
    }

    /**
     * Clear property cache (useful for testing or runtime config changes)
     */
    public void clearCache() {
        resolvedCache.clear();
        logger.info("Configuration cache cleared");
    }

    /**
     * Reload configuration (useful for runtime config changes)
     */
    public synchronized void reload() {
        clearCache();

        // Reload environment-specific properties
        String envConfigPath = "config/" + currentEnvironment + ".properties";
        Properties newEnvProps = loadProperties(envConfigPath);
        environmentProperties.clear();
        environmentProperties.putAll(newEnvProps);

        logger.info("Configuration reloaded for environment: {}", currentEnvironment);
        logConfigurationSummary();
    }

    /**
     * Validate critical configuration properties
     */
    private void validateConfiguration() {
        logger.info("Validating configuration...");

        // Define critical properties that must be present
        String[] criticalProperties = {
                "api.base.url"
        };

        boolean isValid = true;
        for (String property : criticalProperties) {
            if (!hasProperty(property)) {
                logger.error("Critical property missing: {}", property);
                isValid = false;
            }
        }

        if (!isValid) {
            throw new ConfigurationException("Configuration validation failed. Missing critical properties.");
        }

        // Validate URL format for base URL
        String baseUrl = getProperty("api.base.url");
        if (baseUrl != null && !baseUrl.matches("^https?://.*")) {
            logger.warn("Base URL might be invalid: {}", baseUrl);
        }

        logger.info("Configuration validation completed successfully");
    }

    /**
     * Log configuration summary for debugging
     */
    private void logConfigurationSummary() {
        logger.info("=== Configuration Summary ===");
        logger.info("Environment: {}", currentEnvironment);
        logger.info("Base properties loaded: {}", baseProperties.size());
        logger.info("Environment properties loaded: {}", environmentProperties.size());

        // Log key configuration values (mask sensitive data)
        String[] keyProperties = {
                "api.base.url", "api.timeout", "auth.type",
                "retry.enabled", "retry.max.attempts", "health.check.enabled"
        };

        for (String key : keyProperties) {
            String value = getProperty(key);
            if (value != null) {
                // Mask sensitive values
                String displayValue = key.toLowerCase().contains("password") ||
                                      key.toLowerCase().contains("secret") ||
                                      key.toLowerCase().contains("token") ? "****" : value;
                logger.info("{} = {}", key, displayValue);
            }
        }
        logger.info("==============================");
    }

    /**
     * Get all properties with a given prefix
     */
    public Properties getPropertiesWithPrefix(String prefix) {
        Properties result = new Properties();

        // Check base properties
        for (String key : baseProperties.stringPropertyNames()) {
            if (key.startsWith(prefix)) {
                result.setProperty(key, getProperty(key)); // Use getProperty for hierarchy resolution
            }
        }

        // Check environment properties
        for (String key : environmentProperties.stringPropertyNames()) {
            if (key.startsWith(prefix)) {
                result.setProperty(key, getProperty(key)); // Use getProperty for hierarchy resolution
            }
        }

        return result;
    }

    /**
     * Set runtime property (temporary, not persisted)
     */
    public void setRuntimeProperty(String key, String value) {
        System.setProperty(key, value);
        resolvedCache.remove(key); // Invalidate cache
        logger.debug("Runtime property set: {} = {}", key, value);
    }

    /**
     * Remove runtime property
     */
    public void removeRuntimeProperty(String key) {
        System.clearProperty(key);
        resolvedCache.remove(key); // Invalidate cache
        logger.debug("Runtime property removed: {}", key);
    }

    /**
     * Get configuration as string (for debugging)
     */
    public String getConfigurationAsString() {
        StringBuilder sb = new StringBuilder();
        sb.append("Configuration Summary:\n");
        sb.append("Environment: ").append(currentEnvironment).append("\n");
        sb.append("Properties loaded: ").append(baseProperties.size() + environmentProperties.size()).append("\n\n");

        // Add all properties (mask sensitive ones)
        Properties allProps = new Properties();
        allProps.putAll(baseProperties);
        allProps.putAll(environmentProperties);

        allProps.stringPropertyNames().stream()
                .sorted()
                .forEach(key -> {
                    String value = getProperty(key);
                    String displayValue = key.toLowerCase().contains("password") ||
                                          key.toLowerCase().contains("secret") ||
                                          key.toLowerCase().contains("token") ? "****" : value;
                    sb.append(key).append(" = ").append(displayValue).append("\n");
                });

        return sb.toString();
    }

    /**
     * Configuration Exception
     */
    public static class ConfigurationException extends RuntimeException {
        public ConfigurationException(String message) {
            super(message);
        }

        public ConfigurationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}