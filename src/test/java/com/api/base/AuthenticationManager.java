package com.api.base;

import io.restassured.specification.RequestSpecification;
import com.api.utils.ConfigManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Centralized authentication manager supporting multiple authentication strategies.
 * Thread-safe design with automatic token refresh and caching capabilities.
 */
public class AuthenticationManager {

    private static final Logger logger = LogManager.getLogger(AuthenticationManager.class);
    private static volatile AuthenticationManager instance;
    private static final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    private final ConfigManager configManager;
    private final ConcurrentHashMap<String, AuthToken> tokenCache;
    private volatile AuthStrategy currentAuthStrategy;

    private AuthenticationManager() {
        this.configManager = ConfigManager.getInstance();
        this.tokenCache = new ConcurrentHashMap<>();
    }

    /**
     * Thread-safe singleton instance
     */
    public static AuthenticationManager getInstance() {
        if (instance == null) {
            synchronized (AuthenticationManager.class) {
                if (instance == null) {
                    instance = new AuthenticationManager();
                }
            }
        }
        return instance;
    }

    /**
     * Authentication Strategy Interface
     */
    public interface AuthStrategy {
        RequestSpecification applyAuth(RequestSpecification requestSpec);
        boolean requiresRefresh();
        void refreshAuth();
        String getAuthType();
    }

    /**
     * OAuth2 Bearer Token Authentication Strategy
     */
    public static class OAuth2Strategy implements AuthStrategy {
        private final String tokenEndpoint;
        private final String clientId;
        private final String clientSecret;
        private final String scope;
        private volatile String accessToken;
        private volatile LocalDateTime tokenExpiry;

        public OAuth2Strategy(String tokenEndpoint, String clientId, String clientSecret, String scope) {
            this.tokenEndpoint = tokenEndpoint;
            this.clientId = clientId;
            this.clientSecret = clientSecret;
            this.scope = scope;
        }

        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            if (requiresRefresh()) {
                refreshAuth();
            }
            return requestSpec.header("Authorization", "Bearer " + accessToken);
        }

        @Override
        public boolean requiresRefresh() {
            return accessToken == null ||
                   tokenExpiry == null ||
                   LocalDateTime.now().plus(5, ChronoUnit.MINUTES).isAfter(tokenExpiry);
        }

        @Override
        public void refreshAuth() {
            try {
                logger.info("Refreshing OAuth2 token for client: {}", clientId);

                // Implementation would make actual OAuth2 token request
                // This is a simplified example
                String tokenRequest = String.format(
                        "grant_type=client_credentials&client_id=%s&client_secret=%s&scope=%s",
                        clientId, clientSecret, scope);

                // Mock token response - replace with actual HTTP call
                this.accessToken = "mock_access_token_" + System.currentTimeMillis();
                this.tokenExpiry = LocalDateTime.now().plus(3600, ChronoUnit.SECONDS);

                logger.info("OAuth2 token refreshed successfully, expires at: {}", tokenExpiry);

            } catch (Exception e) {
                logger.error("Failed to refresh OAuth2 token", e);
                throw new AuthenticationException("OAuth2 token refresh failed", e);
            }
        }

        @Override
        public String getAuthType() {
            return "OAuth2";
        }
    }

    /**
     * Basic Authentication Strategy
     */
    public static class BasicAuthStrategy implements AuthStrategy {
        private final String username;
        private final String password;
        private final String encodedCredentials;

        public BasicAuthStrategy(String username, String password) {
            this.username = username;
            this.password = password;
            this.encodedCredentials = Base64.getEncoder()
                    .encodeToString((username + ":" + password).getBytes());
        }

        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            return requestSpec.header("Authorization", "Basic " + encodedCredentials);
        }

        @Override
        public boolean requiresRefresh() {
            return false; // Basic auth doesn't expire
        }

        @Override
        public void refreshAuth() {
            // No refresh needed for basic auth
        }

        @Override
        public String getAuthType() {
            return "BasicAuth";
        }
    }

    /**
     * API Key Authentication Strategy
     */
    public static class ApiKeyStrategy implements AuthStrategy {
        private final String apiKey;
        private final String headerName;

        public ApiKeyStrategy(String apiKey, String headerName) {
            this.apiKey = apiKey;
            this.headerName = headerName != null ? headerName : "X-API-Key";
        }

        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            return requestSpec.header(headerName, apiKey);
        }

        @Override
        public boolean requiresRefresh() {
            return false; // API keys typically don't expire
        }

        @Override
        public void refreshAuth() {
            // No refresh needed for API key
        }

        @Override
        public String getAuthType() {
            return "ApiKey";
        }
    }

    /**
     * No Authentication Strategy
     */
    public static class NoAuthStrategy implements AuthStrategy {
        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            return requestSpec; // No auth headers added
        }

        @Override
        public boolean requiresRefresh() {
            return false;
        }

        @Override
        public void refreshAuth() {
            // No auth to refresh
        }

        @Override
        public String getAuthType() {
            return "NoAuth";
        }
    }

    /**
     * Custom Authentication Exception
     */
    public static class AuthenticationException extends RuntimeException {
        public AuthenticationException(String message) {
            super(message);
        }

        public AuthenticationException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Internal token cache structure
     */
    private static class AuthToken {
        final String token;
        final LocalDateTime expiry;
        final String type;

        AuthToken(String token, LocalDateTime expiry, String type) {
            this.token = token;
            this.expiry = expiry;
            this.type = type;
        }

        boolean isExpired() {
            return expiry != null && LocalDateTime.now().isAfter(expiry);
        }
    }

    // Public API Methods

    /**
     * Configure authentication strategy for the current context
     */
    public void configureAuth(AuthStrategy authStrategy) {
        lock.writeLock().lock();
        try {
            this.currentAuthStrategy = authStrategy;
            logger.info("Authentication strategy configured: {}", authStrategy.getAuthType());
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Apply authentication to request specification
     */
    public RequestSpecification applyAuth(RequestSpecification requestSpec) {
        lock.readLock().lock();
        try {
            if (currentAuthStrategy == null) {
                logger.warn("No authentication strategy configured");
                return requestSpec;
            }

            if (currentAuthStrategy.requiresRefresh()) {
                // Upgrade to write lock for refresh
                lock.readLock().unlock();
                lock.writeLock().lock();
                try {
                    // Double-check after acquiring write lock
                    if (currentAuthStrategy.requiresRefresh()) {
                        currentAuthStrategy.refreshAuth();
                    }
                } finally {
                    lock.writeLock().unlock();
                    lock.readLock().lock(); // Downgrade back to read lock
                }
            }

            return currentAuthStrategy.applyAuth(requestSpec);

        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Check if valid authentication is available
     */
    public boolean hasValidAuth() {
        lock.readLock().lock();
        try {
            return currentAuthStrategy != null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Get current authentication type
     */
    public String getCurrentAuthType() {
        lock.readLock().lock();
        try {
            return currentAuthStrategy != null ? currentAuthStrategy.getAuthType() : "None";
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Force refresh of current authentication
     */
    public void forceRefresh() {
        lock.writeLock().lock();
        try {
            if (currentAuthStrategy != null) {
                logger.info("Forcing authentication refresh for: {}", currentAuthStrategy.getAuthType());
                currentAuthStrategy.refreshAuth();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Clear current authentication strategy
     */
    public void clearAuth() {
        lock.writeLock().lock();
        try {
            this.currentAuthStrategy = null;
            this.tokenCache.clear();
            logger.info("Authentication cleared");
        } finally {
            lock.writeLock().unlock();
        }
    }

    // Factory methods for common authentication strategies

    /**
     * Create OAuth2 strategy from configuration
     */
    public static OAuth2Strategy createOAuth2FromConfig() {
        ConfigManager config = ConfigManager.getInstance();
        return new OAuth2Strategy(
                config.getProperty("auth.oauth2.token.endpoint"),
                config.getProperty("auth.oauth2.client.id"),
                config.getProperty("auth.oauth2.client.secret"),
                config.getProperty("auth.oauth2.scope", "")
        );
    }

    /**
     * Create Basic Auth strategy from configuration
     */
    public static BasicAuthStrategy createBasicAuthFromConfig() {
        ConfigManager config = ConfigManager.getInstance();
        return new BasicAuthStrategy(
                config.getProperty("auth.basic.username"),
                config.getProperty("auth.basic.password")
        );
    }

    /**
     * Create API Key strategy from configuration
     */
    public static ApiKeyStrategy createApiKeyFromConfig() {
        ConfigManager config = ConfigManager.getInstance();
        return new ApiKeyStrategy(
                config.getProperty("auth.apikey.value"),
                config.getProperty("auth.apikey.header", "X-API-Key")
        );
    }

    /**
     * Create No Auth strategy
     */
    public static NoAuthStrategy createNoAuth() {
        return new NoAuthStrategy();
    }
}