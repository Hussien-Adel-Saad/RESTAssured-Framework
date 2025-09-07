package com.api.services.rest;

import com.api.base.AuthenticationManager;
import com.api.base.BaseService;
import com.api.base.AuthenticationManager.AuthStrategy;
import com.api.models.requests.CreateUserRequest;
import com.api.models.requests.UpdateUserRequest;
import com.api.models.responses.User;
import io.restassured.response.Response;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * User service implementation providing user-related API operations.
 * Demonstrates the Service Object Model pattern with BaseService inheritance.
 */
public class UserService extends BaseService {

    private static final Logger logger = LogManager.getLogger(UserService.class);

    // Service-specific endpoints
    private static final String USERS_ENDPOINT = "/users";
    private static final String USER_BY_ID_ENDPOINT = "/users/{id}";
    private static final String USER_POSTS_ENDPOINT = "/users/{id}/posts";
    private static final String USER_ALBUMS_ENDPOINT = "/users/{id}/albums";

    @Override
    protected String getBasePath() {
        return "/"; // JSONPlaceholder doesn't use a specific base path
    }

    @Override
    protected Map<String, String> getDefaultHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        headers.put("User-Agent", "Ultimate-API-Test-Framework/1.0");
        return headers;
    }

    @Override
    protected AuthStrategy getAuthStrategy() {
        String authType = configManager.getProperty("auth.type", "none");

        switch (authType.toLowerCase()) {
            case "oauth2":
                return AuthenticationManager.createOAuth2FromConfig();
            case "basic":
                return AuthenticationManager.createBasicAuthFromConfig();
            case "apikey":
                return AuthenticationManager.createApiKeyFromConfig();
            case "none":
            default:
                return AuthenticationManager.createNoAuth();
        }
    }

    @Override
    protected String getHealthCheckEndpoint() {
        return USERS_ENDPOINT; // Use users endpoint as health check
    }

    // User CRUD Operations

    /**
     * Get all users
     */
    public Response getAllUsers() {
        logger.info("Fetching all users");
        return executeGet(USERS_ENDPOINT);
    }

    /**
     * Get user by ID
     */
    public Response getUserById(int userId) {
        logger.info("Fetching user with ID: {}", userId);

        addPathParams(Map.of("id", userId));
        return executeGet(USER_BY_ID_ENDPOINT);
    }

    /**
     * Create new user
     */
    public Response createUser(CreateUserRequest userRequest) {
        logger.info("Creating new user: {}", userRequest.getName());
        return executePost(USERS_ENDPOINT, userRequest);
    }

    /**
     * Update existing user
     */
    public Response updateUser(int userId, UpdateUserRequest userRequest) {
        logger.info("Updating user with ID: {}", userId);

        addPathParams(Map.of("id", userId));
        return executePut(USER_BY_ID_ENDPOINT, userRequest);
    }

    /**
     * Partially update user
     */
    public Response patchUser(int userId, UpdateUserRequest userRequest) {
        logger.info("Partially updating user with ID: {}", userId);

        addPathParams(Map.of("id", userId));
        return executePatch(USER_BY_ID_ENDPOINT, userRequest);
    }

    /**
     * Delete user
     */
    public Response deleteUser(int userId) {
        logger.info("Deleting user with ID: {}", userId);

        addPathParams(Map.of("id", userId));
        return executeDelete(USER_BY_ID_ENDPOINT);
    }

    // User-related Resource Operations

    /**
     * Get posts by user ID
     */
    public Response getUserPosts(int userId) {
        logger.info("Fetching posts for user ID: {}", userId);

        addPathParams(Map.of("id", userId));
        return executeGet(USER_POSTS_ENDPOINT);
    }

    /**
     * Get albums by user ID
     */
    public Response getUserAlbums(int userId) {
        logger.info("Fetching albums for user ID: {}", userId);

        addPathParams(Map.of("id", userId));
        return executeGet(USER_ALBUMS_ENDPOINT);
    }

    // Query Operations with Parameters

    /**
     * Search users by email domain
     */
    public Response searchUsersByEmailDomain(String domain) {
        logger.info("Searching users by email domain: {}", domain);

        // JSONPlaceholder doesn't support this query, but demonstrates parameter usage
        addQueryParams(Map.of("email_like", "@" + domain));
        return executeGet(USERS_ENDPOINT);
    }

    /**
     * Get users with pagination
     */
    public Response getUsersWithPagination(int page, int limit) {
        logger.info("Fetching users with pagination - page: {}, limit: {}", page, limit);

        Map<String, Object> queryParams = new HashMap<>();
        queryParams.put("_page", page);
        queryParams.put("_limit", limit);

        addQueryParams(queryParams);
        return executeGet(USERS_ENDPOINT);
    }

    // Convenience Methods for Response Handling

    /**
     * Get all users and deserialize to User objects
     */
    public List<User> getAllUsersAsList() {
        Response response = getAllUsers();
        response.then().statusCode(200);

        return response.jsonPath().getList(".", User.class);
    }

    /**
     * Get user by ID and deserialize to User object
     */
    public User getUserByIdAsObject(int userId) {
        Response response = getUserById(userId);
        response.then().statusCode(200);

        return response.as(User.class);
    }

    /**
     * Create user and return the created User object
     */
    public User createUserAndReturn(CreateUserRequest userRequest) {
        Response response = createUser(userRequest);
        response.then().statusCode(201);

        return response.as(User.class);
    }

    // Validation Helper Methods

    /**
     * Validate user response structure
     */
    public void validateUserResponseStructure(Response response) {
        response.then()
                .statusCode(200)
                .body("id", org.hamcrest.Matchers.notNullValue())
                .body("name", org.hamcrest.Matchers.notNullValue())
                .body("username", org.hamcrest.Matchers.notNullValue())
                .body("email", org.hamcrest.Matchers.matchesPattern(".*@.*\\..*"));
    }

    /**
     * Validate users list response structure
     */
    public void validateUsersListResponseStructure(Response response) {
        response.then()
                .statusCode(200)
                .body("size()", org.hamcrest.Matchers.greaterThan(0))
                .body("[0].id", org.hamcrest.Matchers.notNullValue())
                .body("[0].name", org.hamcrest.Matchers.notNullValue());
    }

    // Business Logic Validation Methods

    /**
     * Verify user creation follows business rules
     */
    public void validateUserCreation(CreateUserRequest request, User createdUser) {
        if (!request.getName().equals(createdUser.getName())) {
            throw new AssertionError("Created user name doesn't match request");
        }

        if (!request.getEmail().equals(createdUser.getEmail())) {
            throw new AssertionError("Created user email doesn't match request");
        }

        logger.info("User creation validation passed for user: {}", createdUser.getName());
    }

    /**
     * Verify user update follows business rules
     */
    public void validateUserUpdate(UpdateUserRequest request, User updatedUser, User originalUser) {
        // ID should remain unchanged
        if (!originalUser.getId().equals(updatedUser.getId())) {
            throw new AssertionError("User ID should not change during update");
        }

        // Updated fields should match request
        if (request.getName() != null && !request.getName().equals(updatedUser.getName())) {
            throw new AssertionError("Updated user name doesn't match request");
        }

        if (request.getEmail() != null && !request.getEmail().equals(updatedUser.getEmail())) {
            throw new AssertionError("Updated user email doesn't match request");
        }

        logger.info("User update validation passed for user ID: {}", updatedUser.getId());
    }
}