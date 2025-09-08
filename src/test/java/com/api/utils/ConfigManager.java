package com.api.utils;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Unified Configuration Manager - Simple, Clean, and Powerful.
 * <p>
 * Features:
 * - Hierarchical property resolution with environment profiles
 * - Thread-safe design with efficient caching
 * - Runtime property switching and validation
 * - Support for encrypted/sensitive properties
 * - Simple API with type-safe property getters
 * - Hot-reload capabilities for configuration changes
 * <p>
 * Property Resolution Hierarchy (highest to lowest priority):
 * 1. Runtime overrides (setRuntimeProperty)
 * 2. System Properties (-Dkey=value)
 * 3. Environment Variables (KEY_NAME format)
 * 4. Profile-specific properties (dev.properties, prod.properties, etc.)
 * 5. Base properties (base.properties)
 * <p>
 * Environment Detection:
 * - System Property: -Dtest.environment=prod
 * - Environment Variable: TEST_ENVIRONMENT=prod
 * - Maven Profile: -Dmaven.profile.active=prod
 * - Default: dev
 */
public class ConfigManager {

    private static final Logger logger = LogManager.getLogger(ConfigManager.class);
    private static volatile ConfigManager instance;
    private static final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    // Configuration storage
    private final Map<String, Properties> profileConfigs;
    private final Properties runtimeOverrides;
    private final ConcurrentHashMap<String, String> cache;
    private final Set<String> sensitiveKeys;

    // Current state
    private volatile String currentProfile;
    private volatile boolean initialized = false;

    private ConfigManager() {
        this.profileConfigs = new ConcurrentHashMap<>();
        this.runtimeOverrides = new Properties();
        this.cache = new ConcurrentHashMap<>();
        this.sensitiveKeys = new HashSet<>();

        initialize();
    }

    /**
     * Get singleton instance (thread-safe)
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
     * Initialize configuration system
     */
    private void initialize() {
        try {
            // Determine current environment/profile
            this.currentProfile = determineProfile();
            logger.info("Initializing ConfigManager for profile: {}", currentProfile);

            // Load configuration hierarchy
            loadConfigurationHierarchy();

            // Mark as initialized
            this.initialized = true;

            // Log summary
            logConfigurationSummary();

            logger.info("ConfigManager initialization completed successfully");

        } catch (Exception e) {
            logger.error("ConfigManager initialization failed", e);
            throw new ConfigurationException("Failed to initialize ConfigManager", e);
        }
    }

    /**
     * Determine current profile from various sources
     */
    private String determineProfile() {
        // Priority order for profile detection
        String profile = System.getProperty("test.environment");
        if (profile == null) profile = System.getProperty("config.profile");
        if (profile == null) profile = System.getenv("TEST_ENVIRONMENT");
        if (profile == null) profile = System.getenv("CONFIG_PROFILE");
        if (profile == null) profile = System.getProperty("maven.profile.active");
        if (profile == null) profile = System.getProperty("spring.profiles.active");
        if (profile == null) profile = "dev"; // Default

        return profile.toLowerCase().trim();
    }

    /**
     * Load configuration hierarchy: base -> profile -> secrets
     */
    private void loadConfigurationHierarchy() {
        // 1. Load base configuration (always present)
        Properties baseConfig = loadPropertiesFile("config/base.properties");
        profileConfigs.put("base", baseConfig);
        logger.info("Loaded base configuration: {} properties", baseConfig.size());

        // 2. Load profile-specific configuration
        String profileFile = "config/" + currentProfile + ".properties";
        Properties profileConfig = loadPropertiesFile(profileFile);
        profileConfigs.put("profile", profileConfig);
        logger.info("Loaded profile '{}' configuration: {} properties", currentProfile, profileConfig.size());

        // 3. Load local overrides (optional - for local development)
        Properties localConfig = loadPropertiesFile("config/local.properties");
        if (!localConfig.isEmpty()) {
            profileConfigs.put("local", localConfig);
            logger.info("Loaded local configuration: {} properties", localConfig.size());
        }

        // 4. Load secrets (optional - encrypted sensitive data)
        Properties secretsConfig = loadPropertiesFile("config/secrets.properties");
        if (!secretsConfig.isEmpty()) {
            profileConfigs.put("secrets", secretsConfig);
            // Mark all secret keys as sensitive for masking
            sensitiveKeys.addAll(secretsConfig.stringPropertyNames());
            logger.info("Loaded secrets configuration: {} properties", secretsConfig.size());
        }
    }

    /**
     * Load properties file with error handling
     */
    private Properties loadPropertiesFile(String resourcePath) {
        Properties props = new Properties();

        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            if (inputStream != null) {
                props.load(inputStream);
                logger.debug("Successfully loaded: {}", resourcePath);
            } else {
                logger.debug("Optional file not found: {}", resourcePath);
            }
        } catch (IOException e) {
            logger.warn("Failed to load {}: {}", resourcePath, e.getMessage());
        }

        return props;
    }

    // === PUBLIC API - PROPERTY GETTERS ===

    /**
     * Get string property with hierarchical resolution
     */
    public String getProperty(String key) {
        if (key == null || key.trim().isEmpty()) {
            return null;
        }

        lock.readLock().lock();
        try {
            // Check cache first
            String cachedValue = cache.get(key);
            if (cachedValue != null) {
                return decryptIfNeeded(key, cachedValue);
            }

            // Resolve from hierarchy
            String value = resolveProperty(key);

            // Cache the result
            if (value != null) {
                cache.put(key, value);
                return decryptIfNeeded(key, value);
            }

            return null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Get property with default value
     */
    public String getProperty(String key, String defaultValue) {
        String value = getProperty(key);
        return value != null ? value : defaultValue;
    }

    /**
     * Get integer property
     */
    public int getIntProperty(String key, int defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            try {
                return Integer.parseInt(value.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid integer for '{}': '{}'. Using default: {}", key, value, defaultValue);
            }
        }
        return defaultValue;
    }

    /**
     * Get long property
     */
    public long getLongProperty(String key, long defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            try {
                return Long.parseLong(value.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid long for '{}': '{}'. Using default: {}", key, value, defaultValue);
            }
        }
        return defaultValue;
    }

    /**
     * Get boolean property
     */
    public boolean getBooleanProperty(String key, boolean defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            return Boolean.parseBoolean(value.trim());
        }
        return defaultValue;
    }

    /**
     * Get double property
     */
    public double getDoubleProperty(String key, double defaultValue) {
        String value = getProperty(key);
        if (value != null) {
            try {
                return Double.parseDouble(value.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid double for '{}': '{}'. Using default: {}", key, value, defaultValue);
            }
        }
        return defaultValue;
    }

    /**
     * Check if property exists
     */
    public boolean hasProperty(String key) {
        return getProperty(key) != null;
    }

    // === RUNTIME CONFIGURATION MANAGEMENT ===

    /**
     * Set runtime property (highest priority, not persisted)
     */
    public void setRuntimeProperty(String key, String value) {
        lock.writeLock().lock();
        try {
            String oldValue = getProperty(key);
            runtimeOverrides.setProperty(key, value);
            cache.remove(key); // Invalidate cache

            logger.info("Runtime property set: {} = {} (was: {})",
                    key, maskSensitiveValue(key, value), maskSensitiveValue(key, oldValue));
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Remove runtime property
     */
    public void removeRuntimeProperty(String key) {
        lock.writeLock().lock();
        try {
            runtimeOverrides.remove(key);
            cache.remove(key); // Invalidate cache
            logger.info("Runtime property removed: {}", key);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Switch to different profile (for testing)
     */
    public void switchProfile(String newProfile) {
        if (newProfile == null || newProfile.trim().isEmpty()) {
            throw new IllegalArgumentException("Profile name cannot be null or empty");
        }

        lock.writeLock().lock();
        try {
            String oldProfile = this.currentProfile;
            if (newProfile.equals(oldProfile)) {
                logger.info("Already using profile: {}", newProfile);
                return;
            }

            // Load new profile configuration
            String profileFile = "config/" + newProfile.toLowerCase().trim() + ".properties";
            Properties newProfileConfig = loadPropertiesFile(profileFile);

            // Update profile
            this.currentProfile = newProfile.toLowerCase().trim();
            profileConfigs.put("profile", newProfileConfig);

            // Clear cache to force re-resolution
            cache.clear();

            logger.info("Switched profile from '{}' to '{}' ({} properties loaded)",
                    oldProfile, currentProfile, newProfileConfig.size());

        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Reload configuration from files
     */
    public void reload() {
        lock.writeLock().lock();
        try {
            logger.info("Reloading configuration for profile: {}", currentProfile);

            // Clear cache
            cache.clear();

            // Reload configuration hierarchy
            loadConfigurationHierarchy();

            logger.info("Configuration reloaded successfully");
            logConfigurationSummary();

        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Clear property cache
     */
    public void clearCache() {
        lock.writeLock().lock();
        try {
            cache.clear();
            logger.info("Configuration cache cleared");
        } finally {
            lock.writeLock().unlock();
        }
    }

    // === UTILITY METHODS ===

    /**
     * Get current profile name
     */
    public String getCurrentProfile() {
        return currentProfile;
    }

    /**
     * Check if ConfigManager is initialized
     */
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Get all properties with specific prefix
     */
    public Properties getPropertiesWithPrefix(String prefix) {
        if (prefix == null) {
            return new Properties();
        }

        Properties result = new Properties();

        // Get all possible keys from all config sources
        Set<String> allKeys = new HashSet<>();
        profileConfigs.values().forEach(props -> allKeys.addAll(props.stringPropertyNames()));
        allKeys.addAll(runtimeOverrides.stringPropertyNames());

        // Add system properties and env vars that might match
        System.getProperties().stringPropertyNames().forEach(key -> {
            if (key.startsWith(prefix)) allKeys.add(key);
        });

        // Resolve matching properties
        allKeys.stream()
                .filter(key -> key.startsWith(prefix))
                .forEach(key -> {
                    String value = getProperty(key);
                    if (value != null) {
                        result.setProperty(key, value);
                    }
                });

        return result;
    }

    /**
     * Get all resolved properties (for debugging)
     */
    public Map<String, String> getAllResolvedProperties() {
        Map<String, String> result = new HashMap<>();

        // Collect all possible keys
        Set<String> allKeys = new HashSet<>();
        profileConfigs.values().forEach(props -> allKeys.addAll(props.stringPropertyNames()));
        allKeys.addAll(runtimeOverrides.stringPropertyNames());
        allKeys.addAll(System.getProperties().stringPropertyNames());

        // Resolve and add to result (with masking for sensitive keys)
        allKeys.forEach(key -> {
            String value = getProperty(key);
            if (value != null) {
                result.put(key, maskSensitiveValue(key, value));
            }
        });

        return result;
    }

    // === PRIVATE HELPER METHODS ===

    /**
     * Resolve property following hierarchy
     */
    private String resolveProperty(String key) {
        // 1. Runtime overrides (highest priority)
        String value = runtimeOverrides.getProperty(key);
        if (value != null) {
            logger.debug("Property '{}' resolved from runtime overrides", key);
            return value;
        }

        // 2. System Properties
        value = System.getProperty(key);
        if (value != null) {
            logger.debug("Property '{}' resolved from System Properties", key);
            return value;
        }

        // 3. Environment Variables (convert key format: api.base.url -> API_BASE_URL)
        String envKey = key.toUpperCase().replace('.', '_').replace('-', '_');
        value = System.getenv(envKey);
        if (value != null) {
            logger.debug("Property '{}' resolved from Environment Variable '{}'", key, envKey);
            return value;
        }

        // 4. Local overrides (for development)
        Properties localConfig = profileConfigs.get("local");
        if (localConfig != null) {
            value = localConfig.getProperty(key);
            if (value != null) {
                logger.debug("Property '{}' resolved from local overrides", key);
                return value;
            }
        }

        // 5. Secrets configuration
        Properties secretsConfig = profileConfigs.get("secrets");
        if (secretsConfig != null) {
            value = secretsConfig.getProperty(key);
            if (value != null) {
                logger.debug("Property '{}' resolved from secrets configuration", key);
                return value;
            }
        }

        // 6. Profile-specific configuration
        Properties profileConfig = profileConfigs.get("profile");
        if (profileConfig != null) {
            value = profileConfig.getProperty(key);
            if (value != null) {
                logger.debug("Property '{}' resolved from profile '{}' configuration", key, currentProfile);
                return value;
            }
        }

        // 7. Base configuration (lowest priority)
        Properties baseConfig = profileConfigs.get("base");
        if (baseConfig != null) {
            value = baseConfig.getProperty(key);
            if (value != null) {
                logger.debug("Property '{}' resolved from base configuration", key);
                return value;
            }
        }

        logger.debug("Property '{}' not found in any configuration source", key);
        return null;
    }

    /**
     * Decrypt value if it's marked as encrypted
     */
    private String decryptIfNeeded(String key, String value) {
        // Simple decryption for values that start with ENC(...)
        if (value != null && value.startsWith("ENC(") && value.endsWith(")")) {
            try {
                String encoded = value.substring(4, value.length() - 1);
                return new String(Base64.getDecoder().decode(encoded));
            } catch (Exception e) {
                logger.warn("Failed to decrypt property '{}': {}", key, e.getMessage());
                return value; // Return original if decryption fails
            }
        }
        return value;
    }

    /**
     * Check if key contains sensitive information
     */
    private boolean isSensitiveKey(String key) {
        if (sensitiveKeys.contains(key)) return true;

        String lowerKey = key.toLowerCase();
        return lowerKey.contains("password") || lowerKey.contains("secret") ||
                lowerKey.contains("token") || lowerKey.contains("key") ||
                lowerKey.contains("credential") || lowerKey.contains("auth");
    }

    /**
     * Mask sensitive values for logging
     */
    private String maskSensitiveValue(String key, String value) {
        return (value != null && isSensitiveKey(key)) ? "****" : value;
    }

    /**
     * Log configuration summary
     */
    private void logConfigurationSummary() {
        logger.info("=== Configuration Summary ===");
        logger.info("Current Profile: {}", currentProfile);

        int totalProperties = profileConfigs.values().stream()
                .mapToInt(Properties::size)
                .sum();
        logger.info("Total Properties Loaded: {}", totalProperties);

        // Log key configuration values
        String[] importantKeys = {
                "api.base.url", "api.timeout", "auth.type",
                "retry.enabled", "retry.max.attempts", "health.check.enabled"
        };

        for (String key : importantKeys) {
            String value = getProperty(key);
            if (value != null) {
                logger.info("{} = {}", key, maskSensitiveValue(key, value));
            }
        }
        logger.info("=============================");
    }

    // === EXCEPTION CLASS ===

    /**
     * Configuration exception for error handling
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