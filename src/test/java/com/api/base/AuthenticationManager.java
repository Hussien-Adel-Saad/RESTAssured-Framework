package com.api.base;

import io.restassured.specification.RequestSpecification;
import com.api.utils.ConfigManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Authentication Manager with strategy pattern
 * Thread-safe with simplified locking and better extensibility
 */
public class AuthenticationManager {
    private static final Logger logger = LogManager.getLogger(AuthenticationManager.class);
    private static final Map<String, AuthToken> TOKEN_CACHE = new ConcurrentHashMap<>();

    private final ConfigManager configManager;
    private AuthStrategy currentAuthStrategy;

    // Simplified singleton using holder pattern for thread safety
    private static class Holder {
        static final AuthenticationManager INSTANCE = new AuthenticationManager();
    }

    public static AuthenticationManager getInstance() {
        return Holder.INSTANCE;
    }

    private AuthenticationManager() {
        this.configManager = ConfigManager.getInstance();
    }

    /**
     * Simplified Authentication Strategy Interface
     */
    public interface AuthStrategy {
        RequestSpecification applyAuth(RequestSpecification requestSpec);
        boolean requiresRefresh();
        void refreshAuth();
        String getAuthType();

        // Default method for conditional refresh
        default RequestSpecification applyAuthWithRefresh(RequestSpecification requestSpec) {
            if (requiresRefresh()) {
                refreshAuth();
            }
            return applyAuth(requestSpec);
        }
    }

    /**
     * Base class for token-based authentication strategies
     */
    public static abstract class TokenAuthStrategy implements AuthStrategy {
        protected String accessToken;
        protected LocalDateTime tokenExpiry;

        protected boolean isTokenExpired() {
            return accessToken == null ||
                    tokenExpiry == null ||
                    LocalDateTime.now().plus(5, ChronoUnit.MINUTES).isAfter(tokenExpiry);
        }

        @Override
        public boolean requiresRefresh() {
            return isTokenExpired();
        }
    }

    /**
     * OAuth2 Strategy - extends TokenAuthStrategy
     */
    public static class OAuth2Strategy extends TokenAuthStrategy {
        private final String tokenEndpoint;
        private final String clientId;
        private final String clientSecret;
        private final String scope;

        public OAuth2Strategy(String tokenEndpoint, String clientId,
                              String clientSecret, String scope) {
            this.tokenEndpoint = tokenEndpoint;
            this.clientId = clientId;
            this.clientSecret = clientSecret;
            this.scope = scope;
        }

        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            return requestSpec.header("Authorization", "Bearer " + accessToken);
        }

        @Override
        public void refreshAuth() {
            try {
                logger.info("Refreshing OAuth2 token for client: {}", clientId);

                // Implementation would make actual OAuth2 token request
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
        private final String encodedCredentials;

        public BasicAuthStrategy(String username, String password) {
            this.encodedCredentials = Base64.getEncoder()
                    .encodeToString((username + ":" + password).getBytes());
        }

        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            return requestSpec.header("Authorization", "Basic " + encodedCredentials);
        }

        @Override
        public boolean requiresRefresh() {
            return false;
        }

        @Override
        public void refreshAuth() {
            // No refresh needed
        }

        @Override
        public String getAuthType() {
            return "BasicAuth";
        }
    }

    /**
     * API Key Strategy with flexible placement (header, query param, etc.)
     */
    public static class ApiKeyStrategy implements AuthStrategy {
        private final String apiKey;
        private final ApiKeyPlacement placement;
        private final String customName;

        public enum ApiKeyPlacement {
            HEADER, QUERY_PARAM, COOKIE
        }

        public ApiKeyStrategy(String apiKey, ApiKeyPlacement placement, String customName) {
            this.apiKey = apiKey;
            this.placement = placement;
            this.customName = customName != null ? customName :
                    (placement == ApiKeyPlacement.HEADER ? "X-API-Key" : "api_key");
        }

        @Override
        public RequestSpecification applyAuth(RequestSpecification requestSpec) {
            switch (placement) {
                case HEADER:
                    return requestSpec.header(customName, apiKey);
                case QUERY_PARAM:
                    return requestSpec.queryParam(customName, apiKey);
                case COOKIE:
                    return requestSpec.cookie(customName, apiKey);
                default:
                    return requestSpec;
            }
        }

        @Override
        public boolean requiresRefresh() {
            return false;
        }

        @Override
        public void refreshAuth() {
            // No refresh needed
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
            return requestSpec;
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

    // Public API Methods - Simplified and more intuitive

    /**
     * Configure authentication strategy
     */
    public synchronized void configureAuth(AuthStrategy authStrategy) {
        this.currentAuthStrategy = authStrategy;
        logger.info("Authentication strategy configured: {}", authStrategy.getAuthType());
    }

    /**
     * Apply authentication to request specification
     */
    public synchronized void applyAuth(RequestSpecification requestSpec) {
        if (currentAuthStrategy == null) {
            logger.warn("No authentication strategy configured");
            return;
        }

        currentAuthStrategy.applyAuthWithRefresh(requestSpec);
    }

    /**
     * Check if valid authentication is available
     */
    public synchronized boolean hasValidAuth() {
        return currentAuthStrategy != null;
    }

    /**
     * Get current authentication type
     */
    public synchronized String getCurrentAuthType() {
        return currentAuthStrategy != null ? currentAuthStrategy.getAuthType() : "None";
    }

    /**
     * Force refresh of current authentication
     */
    public synchronized void forceRefresh() {
        if (currentAuthStrategy != null) {
            logger.info("Forcing authentication refresh for: {}", currentAuthStrategy.getAuthType());
            currentAuthStrategy.refreshAuth();
        }
    }

    /**
     * Clear current authentication strategy
     */
    public synchronized void clearAuth() {
        this.currentAuthStrategy = null;
        TOKEN_CACHE.clear();
        logger.info("Authentication cleared");
    }

    // Factory methods with simplified configuration access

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
     * Create API Key strategy from configuration with placement option
     */
    public static ApiKeyStrategy createApiKeyFromConfig() {
        ConfigManager config = ConfigManager.getInstance();
        String placementStr = config.getProperty("auth.apikey.placement", "HEADER");
        ApiKeyStrategy.ApiKeyPlacement placement;

        try {
            placement = ApiKeyStrategy.ApiKeyPlacement.valueOf(placementStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            placement = ApiKeyStrategy.ApiKeyPlacement.HEADER;
        }

        return new ApiKeyStrategy(
                config.getProperty("auth.apikey.value"),
                placement,
                config.getProperty("auth.apikey.name")
        );
    }

    /**
     * Create No Auth strategy
     */
    public static NoAuthStrategy createNoAuth() {
        return new NoAuthStrategy();
    }

    /**
     * Helper method to get cached token or compute if absent
     */
    public static String getCachedToken(String key, Supplier<String> tokenSupplier) {
        AuthToken cachedToken = TOKEN_CACHE.get(key);

        if (cachedToken == null || cachedToken.isExpired()) {
            String newToken = tokenSupplier.get();
            LocalDateTime expiry = LocalDateTime.now().plus(3600, ChronoUnit.SECONDS);
            TOKEN_CACHE.put(key, new AuthToken(newToken, expiry, "Bearer"));
            return newToken;
        }

        return cachedToken.token;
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
}