package com.api.utils;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Enhanced Configuration Management System for Phase 2.
 * Provides centralized configuration with environment profiles, runtime switching,
 * validation, encryption support, and configuration watching capabilities.
 */
public class EnhancedConfigManager {

    private static final Logger logger = LogManager.getLogger(EnhancedConfigManager.class);
    private static volatile EnhancedConfigManager instance;
    private static final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    // Configuration storage with hierarchy support
    private final Map<String, Properties> profileConfigs;
    private final Properties runtimeOverrides;
    private final ConcurrentHashMap<String, String> resolvedCache;
    private final Set<String> encryptedKeys;
    private final List<ConfigurationValidator> validators;
    private final List<ConfigChangeListener> changeListeners;

    private volatile String currentProfile;
    private volatile boolean isWatchingEnabled;
    private final ConfigurationEncryption encryption;

    EnhancedConfigManager() {
        this.profileConfigs = new ConcurrentHashMap<>();
        this.runtimeOverrides = new Properties();
        this.resolvedCache = new ConcurrentHashMap<>();
        this.encryptedKeys = new HashSet<>();
        this.validators = new ArrayList<>();
        this.changeListeners = new ArrayList<>();
        this.encryption = new ConfigurationEncryption();

        initializeConfiguration();
        setupDefaultValidators();
    }

    /**
     * Thread-safe singleton instance
     */
    public static EnhancedConfigManager getInstance() {
        if (instance == null) {
            synchronized (EnhancedConfigManager.class) {
                if (instance == null) {
                    instance = new EnhancedConfigManager();
                }
            }
        }
        return instance;
    }

    /**
     * Initialize configuration system
     */
    private void initializeConfiguration() {
        // Determine current profile
        this.currentProfile = determineActiveProfile();
        logger.info("Initializing Enhanced Configuration Manager for profile: {}", currentProfile);

        // Load configuration hierarchy
        loadConfigurationHierarchy();

        // Validate configuration
        validateAllConfigurations();

        // Setup configuration watching if enabled
        setupConfigurationWatching();

        logger.info("Enhanced Configuration Manager initialized successfully");
    }

    /**
     * Determine active profile with multiple fallback options
     */
    private String determineActiveProfile() {
        // Priority: System Property > Environment Variable > JVM Args > Maven Profile > Default
        String profile = System.getProperty("config.profile");
        if (profile == null) {
            profile = System.getProperty("test.environment");
        }
        if (profile == null) {
            profile = System.getenv("CONFIG_PROFILE");
        }
        if (profile == null) {
            profile = System.getenv("TEST_ENVIRONMENT");
        }
        if (profile == null) {
            profile = System.getProperty("maven.profile.active");
        }
        if (profile == null) {
            profile = System.getProperty("spring.profiles.active"); // Spring compatibility
        }
        if (profile == null) {
            profile = "dev"; // Default profile
        }

        return profile.toLowerCase().trim();
    }

    /**
     * Load configuration hierarchy: base -> profile -> local overrides
     */
    private void loadConfigurationHierarchy() {
        // 1. Load base configuration
        Properties baseConfig = loadPropertiesFile("config/base.properties");
        profileConfigs.put("base", baseConfig);
        logger.info("Loaded base configuration: {} properties", baseConfig.size());

        // 2. Load profile-specific configuration
        String profileConfigFile = "config/" + currentProfile + ".properties";
        Properties profileConfig = loadPropertiesFile(profileConfigFile);
        profileConfigs.put(currentProfile, profileConfig);
        logger.info("Loaded profile '{}' configuration: {} properties", currentProfile, profileConfig.size());

        // 3. Load local overrides (optional)
        Properties localConfig = loadPropertiesFile("config/local.properties");
        if (!localConfig.isEmpty()) {
            profileConfigs.put("local", localConfig);
            logger.info("Loaded local override configuration: {} properties", localConfig.size());
        }

        // 4. Load environment-specific secrets (optional)
        String secretsFile = "config/secrets-" + currentProfile + ".properties";
        Properties secretsConfig = loadPropertiesFile(secretsFile);
        if (!secretsConfig.isEmpty()) {
            profileConfigs.put("secrets", secretsConfig);
            // Mark all secret keys as encrypted
            encryptedKeys.addAll(secretsConfig.stringPropertyNames());
            logger.info("Loaded secrets configuration: {} properties", secretsConfig.size());
        }
    }

    /**
     * Load properties file with enhanced error handling
     */
    private Properties loadPropertiesFile(String resourcePath) {
        Properties props = new Properties();

        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            if (inputStream != null) {
                props.load(inputStream);
                logger.debug("Successfully loaded properties from: {}", resourcePath);
            } else {
                logger.debug("Properties file not found (optional): {}", resourcePath);
            }
        } catch (IOException e) {
            logger.warn("Failed to load properties from: {} - {}", resourcePath, e.getMessage());
        }

        return props;
    }

    /**
     * Get property value with enhanced resolution logic
     */
    public String getProperty(String key) {
        lock.readLock().lock();
        try {
            // Check cache first
            String cachedValue = resolvedCache.get(key);
            if (cachedValue != null) {
                return decrypt(key, cachedValue);
            }

            String value = resolvePropertyValue(key);

            // Cache the resolved value (keep encrypted if applicable)
            if (value != null) {
                resolvedCache.put(key, value);
                return decrypt(key, value);
            }

            return null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Enhanced property resolution with full hierarchy support
     */
    private String resolvePropertyValue(String key) {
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

        // 3. Environment Variables (with key transformation)
        String envKey = key.toUpperCase().replace('.', '_').replace('-', '_');
        value = System.getenv(envKey);
        if (value != null) {
            logger.debug("Property '{}' resolved from Environment Variable '{}'", key, envKey);
            return value;
        }

        // 4. Local overrides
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
        Properties profileConfig = profileConfigs.get(currentProfile);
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
     * Get property with type conversion and validation
     */
    public <T> T getProperty(String key, Class<T> type, T defaultValue) {
        String stringValue = getProperty(key);
        if (stringValue == null) {
            return defaultValue;
        }

        try {
            return convertValue(stringValue, type);
        } catch (Exception e) {
            logger.warn("Failed to convert property '{}' value '{}' to type {}: {}. Using default: {}",
                    key, stringValue, type.getSimpleName(), e.getMessage(), defaultValue);
            return defaultValue;
        }
    }

    /**
     * Type conversion utility
     */
    @SuppressWarnings("unchecked")
    private <T> T convertValue(String value, Class<T> type) {
        if (type == String.class) {
            return (T) value;
        } else if (type == Integer.class || type == int.class) {
            return (T) Integer.valueOf(value);
        } else if (type == Long.class || type == long.class) {
            return (T) Long.valueOf(value);
        } else if (type == Boolean.class || type == boolean.class) {
            return (T) Boolean.valueOf(value);
        } else if (type == Double.class || type == double.class) {
            return (T) Double.valueOf(value);
        } else if (type == Float.class || type == float.class) {
            return (T) Float.valueOf(value);
        } else {
            throw new IllegalArgumentException("Unsupported type conversion: " + type.getSimpleName());
        }
    }

    /**
     * Set runtime property with validation and notification
     */
    public void setRuntimeProperty(String key, String value) {
        lock.writeLock().lock();
        try {
            String oldValue = getProperty(key);
            runtimeOverrides.setProperty(key, value);
            resolvedCache.remove(key); // Invalidate cache

            // Validate new configuration
            validateProperty(key, value);

            // Notify listeners
            notifyConfigurationChange(key, oldValue, value);

            logger.info("Runtime property set: {} = {} (was: {})", key, value, oldValue);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Switch to different configuration profile
     */
    public void switchProfile(String newProfile) {
        lock.writeLock().lock();
        try {
            if (newProfile.equals(currentProfile)) {
                logger.info("Already using profile: {}", newProfile);
                return;
            }

            String oldProfile = currentProfile;

            // Load new profile configuration
            String profileConfigFile = "config/" + newProfile + ".properties";
            Properties newProfileConfig = loadPropertiesFile(profileConfigFile);

            if (newProfileConfig.isEmpty()) {
                throw new ConfigurationException("Profile configuration not found: " + newProfile);
            }

            // Switch profile
            this.currentProfile = newProfile;
            profileConfigs.put(newProfile, newProfileConfig);

            // Clear cache to force re-resolution
            resolvedCache.clear();

            // Validate new configuration
            validateAllConfigurations();

            // Notify listeners
            notifyProfileChange(oldProfile, newProfile);

            logger.info("Switched configuration profile from '{}' to '{}'", oldProfile, newProfile);

        } catch (Exception e) {
            logger.error("Failed to switch to profile '{}': {}", newProfile, e.getMessage());
            throw new ConfigurationException("Profile switch failed", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Configuration validation framework
     */
    private void setupDefaultValidators() {
        // URL validation
        addValidator(new ConfigurationValidator() {
            @Override
            public boolean isApplicable(String key) {
                return key.toLowerCase().contains("url") || key.toLowerCase().contains("endpoint");
            }

            @Override
            public ValidationResult validate(String key, String value) {
                if (value != null && !value.matches("^https?://.*")) {
                    return ValidationResult.error("Invalid URL format: " + value);
                }
                return ValidationResult.success();
            }
        });

        // Timeout validation
        addValidator(new ConfigurationValidator() {
            @Override
            public boolean isApplicable(String key) {
                return key.toLowerCase().contains("timeout") || key.toLowerCase().contains("delay");
            }

            @Override
            public ValidationResult validate(String key, String value) {
                try {
                    int timeout = Integer.parseInt(value);
                    if (timeout < 0) {
                        return ValidationResult.error("Timeout cannot be negative: " + value);
                    }
                    if (timeout > 300000) { // 5 minutes max
                        return ValidationResult.warning("Very high timeout value: " + value);
                    }
                    return ValidationResult.success();
                } catch (NumberFormatException e) {
                    return ValidationResult.error("Invalid timeout format: " + value);
                }
            }
        });

        // Required properties validation
        addValidator(new ConfigurationValidator() {
            private final Set<String> requiredKeys = Set.of(
                    "api.base.url", "retry.max.attempts"
            );

            @Override
            public boolean isApplicable(String key) {
                return requiredKeys.contains(key);
            }

            @Override
            public ValidationResult validate(String key, String value) {
                if (value == null || value.trim().isEmpty()) {
                    return ValidationResult.error("Required property is missing or empty: " + key);
                }
                return ValidationResult.success();
            }
        });
    }

    /**
     * Add configuration validator
     */
    public void addValidator(ConfigurationValidator validator) {
        validators.add(validator);
        logger.debug("Added configuration validator: {}", validator.getClass().getSimpleName());
    }

    /**
     * Validate single property
     */
    private void validateProperty(String key, String value) {
        for (ConfigurationValidator validator : validators) {
            if (validator.isApplicable(key)) {
                ValidationResult result = validator.validate(key, value);
                if (result.hasError()) {
                    throw new ConfigurationException("Validation failed for " + key + ": " + result.getMessage());
                } else if (result.hasWarning()) {
                    logger.warn("Configuration warning for {}: {}", key, result.getMessage());
                }
            }
        }
    }

    /**
     * Validate all loaded configurations
     */
    private void validateAllConfigurations() {
        logger.info("Validating all configuration properties...");

        Set<String> allKeys = new HashSet<>();
        profileConfigs.values().forEach(props -> allKeys.addAll(props.stringPropertyNames()));
        allKeys.addAll(runtimeOverrides.stringPropertyNames());

        for (String key : allKeys) {
            try {
                validateProperty(key, getProperty(key));
            } catch (ConfigurationException e) {
                logger.error("Configuration validation failed: {}", e.getMessage());
                throw e;
            }
        }

        logger.info("Configuration validation completed successfully");
    }

    /**
     * Configuration watching setup (for future file-based watching)
     */
    private void setupConfigurationWatching() {
        this.isWatchingEnabled = Boolean.parseBoolean(getProperty("config.watch.enabled", String.class, "false"));
        if (isWatchingEnabled) {
            logger.info("Configuration watching enabled");
            // Implementation for file watching would go here
            // This could use Java NIO WatchService for file system monitoring
        }
    }

    /**
     * Encryption/Decryption support
     */
    private String decrypt(String key, String value) {
        if (encryptedKeys.contains(key) && value != null) {
            return encryption.decrypt(value);
        }
        return value;
    }

    /**
     * Add configuration change listener
     */
    public void addChangeListener(ConfigChangeListener listener) {
        changeListeners.add(listener);
        logger.debug("Added configuration change listener: {}", listener.getClass().getSimpleName());
    }

    /**
     * Notify configuration change
     */
    private void notifyConfigurationChange(String key, String oldValue, String newValue) {
        for (ConfigChangeListener listener : changeListeners) {
            try {
                listener.onConfigurationChange(key, oldValue, newValue);
            } catch (Exception e) {
                logger.warn("Configuration change listener failed: {}", e.getMessage());
            }
        }
    }

    /**
     * Notify profile change
     */
    private void notifyProfileChange(String oldProfile, String newProfile) {
        for (ConfigChangeListener listener : changeListeners) {
            try {
                listener.onProfileChange(oldProfile, newProfile);
            } catch (Exception e) {
                logger.warn("Profile change listener failed: {}", e.getMessage());
            }
        }
    }

    // Getters and utility methods

    public String getCurrentProfile() {
        return currentProfile;
    }

    public Set<String> getAvailableProfiles() {
        return new HashSet<>(profileConfigs.keySet());
    }

    public Properties getProfileProperties(String profile) {
        Properties props = profileConfigs.get(profile);
        return props != null ? new Properties(props) : new Properties();
    }

    public Map<String, String> getAllResolvedProperties() {
        Map<String, String> result = new HashMap<>();
        Set<String> allKeys = new HashSet<>();

        profileConfigs.values().forEach(props -> allKeys.addAll(props.stringPropertyNames()));
        allKeys.addAll(runtimeOverrides.stringPropertyNames());

        for (String key : allKeys) {
            String value = getProperty(key);
            if (value != null) {
                // Mask sensitive values in output
                if (isSensitiveKey(key)) {
                    result.put(key, "****");
                } else {
                    result.put(key, value);
                }
            }
        }

        return result;
    }

    private boolean isSensitiveKey(String key) {
        String lowerKey = key.toLowerCase();
        return lowerKey.contains("password") || lowerKey.contains("secret") ||
               lowerKey.contains("token") || lowerKey.contains("key") ||
               lowerKey.contains("credential");
    }

    public void clearCache() {
        lock.writeLock().lock();
        try {
            resolvedCache.clear();
            logger.info("Configuration cache cleared");
        } finally {
            lock.writeLock().unlock();
        }
    }

    // Supporting classes and interfaces

    /**
     * Configuration Validator Interface
     */
    public interface ConfigurationValidator {
        boolean isApplicable(String key);
        ValidationResult validate(String key, String value);
    }

    /**
     * Validation Result
     */
    public static class ValidationResult {
        private final boolean success;
        private final String message;
        private final boolean isWarning;

        private ValidationResult(boolean success, String message, boolean isWarning) {
            this.success = success;
            this.message = message;
            this.isWarning = isWarning;
        }

        public static ValidationResult success() {
            return new ValidationResult(true, null, false);
        }

        public static ValidationResult error(String message) {
            return new ValidationResult(false, message, false);
        }

        public static ValidationResult warning(String message) {
            return new ValidationResult(true, message, true);
        }

        public boolean hasError() { return !success; }
        public boolean hasWarning() { return isWarning; }
        public String getMessage() { return message; }
    }

    /**
     * Configuration Change Listener Interface
     */
    public interface ConfigChangeListener {
        void onConfigurationChange(String key, String oldValue, String newValue);
        void onProfileChange(String oldProfile, String newProfile);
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

    /**
     * Simple Configuration Encryption (placeholder for real implementation)
     */
    private static class ConfigurationEncryption {
        public String decrypt(String encryptedValue) {
            // Placeholder implementation - in real scenario, use proper encryption
            if (encryptedValue.startsWith("ENC(") && encryptedValue.endsWith(")")) {
                // Simple base64 decoding as example
                String encoded = encryptedValue.substring(4, encryptedValue.length() - 1);
                return new String(Base64.getDecoder().decode(encoded));
            }
            return encryptedValue;
        }

        public String encrypt(String plainValue) {
            // Simple base64 encoding as example
            String encoded = Base64.getEncoder().encodeToString(plainValue.getBytes());
            return "ENC(" + encoded + ")";
        }
    }
}