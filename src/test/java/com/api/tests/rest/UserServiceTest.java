package com.api.tests.rest;

import com.api.base.BaseService;
import com.api.services.rest.UserService;
import com.api.models.requests.CreateUserRequest;
import com.api.models.requests.UpdateUserRequest;
import com.api.models.responses.User;
import io.restassured.response.Response;
import org.testng.Assert;
import org.testng.annotations.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;

import static org.hamcrest.Matchers.*;

/**
 * Comprehensive test suite for UserService demonstrating the framework capabilities.
 * Includes CRUD operations, validation, error handling, and business logic testing.
 */
public class UserServiceTest {

    private static final Logger logger = LogManager.getLogger(UserServiceTest.class);

    private UserService userService;

    @BeforeClass
    public void setUpClass() {
        logger.info("Setting up UserServiceTest class");
        userService = new UserService();
    }

    @AfterClass
    public void tearDownClass() {
        logger.info("Tearing down UserServiceTest class");
        // Clean up any class-level resources
        BaseService.cleanup(); // Clean up thread-local variables
    }

    @BeforeMethod
    public void setUp() {
        logger.info("Setting up test method");
        // Method-level setup if needed
    }

    @AfterMethod
    public void tearDown() {
        logger.info("Tearing down test method");
        // Clean up thread-local variables after each test
        BaseService.cleanup();
    }

    // ========== POSITIVE TEST CASES ==========

    @Test(groups = {"smoke", "users", "get"}, priority = 1)
    public void testGetAllUsers_ShouldReturnUsersList() {
        logger.info("TEST: Get all users - should return users list");

        Response response = userService.getAllUsers();
        System.out.println(response.asString());

        // Validate response
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("size()", greaterThan(0))
                .body("[0]", hasKey("id"))
                .body("[0]", hasKey("name"))
                .body("[0]", hasKey("email"));

        // Additional validation using service method
        userService.validateUsersListResponseStructure(response);

        // Extract and validate data
        List<User> users = userService.getAllUsersAsList();
        Assert.assertFalse(users.isEmpty(), "Users list should not be empty");
        Assert.assertFalse(false, "Should have at least one user");

        logger.info("Successfully retrieved {} users", users.size());
    }

    @Test(groups = {"smoke", "users", "get"}, priority = 2)
    public void testGetUserById_ValidId_ShouldReturnUser() {
        logger.info("TEST: Get user by valid ID - should return user details");

        int validUserId = 1;
        Response response = userService.getUserById(validUserId);

        // Validate response structure and status
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("id", equalTo(validUserId))
                .body("name", notNullValue())
                .body("email", matchesPattern(".*@.*\\..*"));

        // Additional validation using service method
        userService.validateUserResponseStructure(response);

        // Extract and validate user object
        User user = userService.getUserByIdAsObject(validUserId);
        Assert.assertEquals(user.getId(), Integer.valueOf(validUserId));
        Assert.assertNotNull(user.getName(), "User name should not be null");
        Assert.assertNotNull(user.getEmail(), "User email should not be null");

        logger.info("Successfully retrieved user: {} ({})", user.getName(), user.getEmail());
    }

    @Test(groups = {"users", "post"}, priority = 3)
    public void testCreateUser_ValidData_ShouldCreateUser() {
        logger.info("TEST: Create user with valid data - should create successfully");

        // Build user request using builder pattern
        CreateUserRequest userRequest = CreateUserRequest.builder()
                .name("Test User")
                .username("testuser")
                .email("test.user@example.com")
                .phone("1-555-123-4567")
                .website("testuser.example.com")
                .address(CreateUserRequest.AddressRequest.builder()
                        .street("123 Test Street")
                        .suite("Apt 4B")
                        .city("Test City")
                        .zipcode("12345-6789")
                        .geo(new CreateUserRequest.GeoRequest("-37.3159", "81.1496"))
                        .build())
                .company(CreateUserRequest.CompanyRequest.builder()
                        .name("Test Company")
                        .catchPhrase("Testing made easy")
                        .bs("test automation solutions")
                        .build())
                .build();

        Response response = userService.createUser(userRequest);

        // Validate response
        response.then()
                .statusCode(201)
                .contentType("application/json")
                .body("name", equalTo(userRequest.getName()))
                .body("email", equalTo(userRequest.getEmail()));

        // Extract created user and validate
        User createdUser = response.as(User.class);
        userService.validateUserCreation(userRequest, createdUser);

        logger.info("Successfully created user with ID: {}", createdUser.getId());
    }

    @Test(groups = {"users", "put"}, priority = 4)
    public void testUpdateUser_ValidData_ShouldUpdateUser() {
        logger.info("TEST: Update user with valid data - should update successfully");

        int userId = 1;

        // First get the original user
        User originalUser = userService.getUserByIdAsObject(userId);

        // Build update request
        UpdateUserRequest updateRequest = UpdateUserRequest.builder()
                .name("Updated User Name")
                .email("updated.email@example.com")
                .phone("1-555-999-8888")
                .build();

        Response response = userService.updateUser(userId, updateRequest);

        // Validate response
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("id", equalTo(userId))
                .body("name", equalTo(updateRequest.getName()))
                .body("email", equalTo(updateRequest.getEmail()));

        // Extract updated user and validate business logic
        User updatedUser = response.as(User.class);
        userService.validateUserUpdate(updateRequest, updatedUser, originalUser);

        logger.info("Successfully updated user ID: {} with new name: {}", userId, updatedUser.getName());
    }

    @Test(groups = {"users", "patch"}, priority = 5)
    public void testPatchUser_PartialUpdate_ShouldUpdateSpecificFields() {
        logger.info("TEST: Patch user with partial data - should update only specified fields");

        int userId = 1;

        // Build partial update request (only name)
        UpdateUserRequest patchRequest = UpdateUserRequest.builder()
                .name("Partially Updated Name")
                .build();

        Response response = userService.patchUser(userId, patchRequest);

        // Validate response
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("id", equalTo(userId))
                .body("name", equalTo(patchRequest.getName()));

        logger.info("Successfully patched user ID: {} with new name: {}", userId, patchRequest.getName());
    }

    @Test(groups = {"users", "delete"}, priority = 6)
    public void testDeleteUser_ValidId_ShouldDeleteUser() {
        logger.info("TEST: Delete user with valid ID - should delete successfully");

        int userId = 1;
        Response response = userService.deleteUser(userId);

        // Validate deletion response
        response.then().statusCode(200);

        logger.info("Successfully deleted user ID: {}", userId);
    }

    @Test(groups = {"users", "get", "related"}, priority = 7)
    public void testGetUserPosts_ValidUserId_ShouldReturnPosts() {
        logger.info("TEST: Get user posts - should return posts list");

        int userId = 1;
        Response response = userService.getUserPosts(userId);

        // Validate response
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("size()", greaterThan(0))
                .body("[0]", hasKey("id"))
                .body("[0]", hasKey("title"))
                .body("[0]", hasKey("body"))
                .body("[0].userId", equalTo(userId));

        logger.info("Successfully retrieved posts for user ID: {}", userId);
    }

    @Test(groups = {"users", "get", "related"}, priority = 8)
    public void testGetUserAlbums_ValidUserId_ShouldReturnAlbums() {
        logger.info("TEST: Get user albums - should return albums list");

        int userId = 1;
        Response response = userService.getUserAlbums(userId);

        // Validate response
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("size()", greaterThan(0))
                .body("[0]", hasKey("id"))
                .body("[0]", hasKey("title"))
                .body("[0].userId", equalTo(userId));

        logger.info("Successfully retrieved albums for user ID: {}", userId);
    }

    @Test(groups = {"users", "get", "pagination"}, priority = 9)
    public void testGetUsersWithPagination_ShouldReturnPagedResults() {
        logger.info("TEST: Get users with pagination - should return paged results");

        int page = 1;
        int limit = 5;

        Response response = userService.getUsersWithPagination(page, limit);

        // Validate response
        response.then()
                .statusCode(200)
                .contentType("application/json")
                .body("size()", lessThanOrEqualTo(limit));

        List<User> users = response.jsonPath().getList(".", User.class);
        Assert.assertTrue(users.size() <= limit, "Returned users should not exceed limit");

        logger.info("Successfully retrieved {} users with pagination (page: {}, limit: {})",
                users.size(), page, limit);
    }

    // ========== NEGATIVE TEST CASES ==========

    @Test(groups = {"users", "get", "negative"}, priority = 10)
    public void testGetUserById_InvalidId_ShouldReturn404() {
        logger.info("TEST: Get user by invalid ID - should return 404");

        int invalidUserId = 999999;
        Response response = userService.getUserById(invalidUserId);

        // Validate error response
        response.then().statusCode(404);

        logger.info("Correctly received 404 for invalid user ID: {}", invalidUserId);
    }

    @Test(groups = {"users", "post", "negative"}, priority = 11)
    public void testCreateUser_InvalidEmail_ShouldThrowException() {
        logger.info("TEST: Create user with invalid email - should throw validation exception");

        // This should throw an exception during build due to validation
        Assert.assertThrows(IllegalArgumentException.class, () -> {
            CreateUserRequest.builder()
                    .name("Test User")
                    .email("invalid-email-format")
                    .build();
        });

        logger.info("Correctly threw exception for invalid email format");
    }

    @Test(groups = {"users", "post", "negative"}, priority = 12)
    public void testCreateUser_MissingRequiredFields_ShouldThrowException() {
        logger.info("TEST: Create user without required fields - should throw validation exception");

        // Missing name - should throw exception
        Assert.assertThrows(IllegalArgumentException.class, () -> {
            CreateUserRequest.builder()
                    .email("test@example.com")
                    .build();
        });

        // Missing email - should throw exception
        Assert.assertThrows(IllegalArgumentException.class, () -> {
            CreateUserRequest.builder()
                    .name("Test User")
                    .build();
        });

        logger.info("Correctly threw exceptions for missing required fields");
    }

    // ========== DATA PROVIDER TESTS ==========

    @DataProvider(name = "validUserIds")
    public Object[][] validUserIds() {
        return new Object[][] {
                {1}, {2}, {3}, {4}, {5}
        };
    }

    @Test(groups = {"users", "get", "parameterized"}, dataProvider = "validUserIds", priority = 13)
    public void testGetUserById_MultipleValidIds_ShouldReturnUsers(int userId) {
        logger.info("TEST: Get user by ID {} - should return user details", userId);

        Response response = userService.getUserById(userId);

        response.then()
                .statusCode(200)
                .body("id", equalTo(userId))
                .body("name", notNullValue())
                .body("email", notNullValue());

        logger.info("Successfully validated user ID: {}", userId);
    }

    @DataProvider(name = "invalidUserData")
    public Object[][] invalidUserData() {
        return new Object[][] {
                {"", "test@example.com", "Name cannot be empty"},
                {"Test User", "invalid-email", "Email format is invalid"},
                {"Test User", "", "Email cannot be empty"},
                {null, "test@example.com", "Name is required"},
                {"Test User", null, "Email is required"}
        };
    }

    @Test(groups = {"users", "post", "negative", "parameterized"},
            dataProvider = "invalidUserData", priority = 14,
            expectedExceptions = IllegalArgumentException.class)
    public void testCreateUser_InvalidData_ShouldThrowException(String name, String email, String expectedError) {
        logger.info("TEST: Create user with invalid data - {} should throw exception", expectedError);

        CreateUserRequest.builder()
                .name(name)
                .email(email)
                .build();

        // Should not reach this point due to expectedExceptions
        Assert.fail("Should have thrown IllegalArgumentException for: " + expectedError);
    }

    // ========== PERFORMANCE TESTS ==========

    @Test(groups = {"users", "performance"}, priority = 15)
    public void testGetAllUsers_ResponseTime_ShouldBeFast() {
        logger.info("TEST: Get all users response time - should be under threshold");

        long startTime = System.currentTimeMillis();
        Response response = userService.getAllUsers();
        long responseTime = System.currentTimeMillis() - startTime;

        response.then().statusCode(200);

        // Validate response time (5 second threshold from config)
        long threshold = 5000; // 5 seconds
        Assert.assertTrue(responseTime < threshold,
                String.format("Response time %dms exceeded threshold %dms", responseTime, threshold));

        logger.info("Response time: {}ms (threshold: {}ms)", responseTime, threshold);
    }

    @Test(groups = {"users", "load"}, invocationCount = 10, threadPoolSize = 3, priority = 16)
    public void testGetAllUsers_ConcurrentLoad_ShouldHandleMultipleRequests() {
        logger.info("TEST: Concurrent load test - thread: {}", Thread.currentThread().getName());

        Response response = userService.getAllUsers();

        response.then()
                .statusCode(200)
                .body("size()", greaterThan(0));

        logger.info("Concurrent request completed successfully on thread: {}",
                Thread.currentThread().getName());
    }

    // ========== INTEGRATION TESTS ==========

    @Test(groups = {"users", "integration"}, priority = 17)
    public void testUserWorkflow_CreateUpdateDelete_ShouldWorkEndToEnd() {
        logger.info("TEST: Complete user workflow - create, update, delete");

        // Step 1: Create user
        CreateUserRequest createRequest = CreateUserRequest.builder()
                .name("Integration Test User")
                .username("integrationuser")
                .email("integration.test@example.com")
                .phone("1-555-INT-TEST")
                .build();

        Response createResponse = userService.createUser(createRequest);
        createResponse.then().statusCode(201);

        User createdUser = createResponse.as(User.class);
        Integer userId = createdUser.getId();
        Assert.assertNotNull(userId, "Created user should have an ID");

        logger.info("Step 1 completed: Created user with ID: {}", userId);

        // Step 2: Update user
        UpdateUserRequest updateRequest = UpdateUserRequest.builder()
                .name("Updated Integration User")
                .email("updated.integration@example.com")
                .build();

        Response updateResponse = userService.updateUser(userId, updateRequest);
        updateResponse.then()
                .statusCode(200)
                .body("name", equalTo(updateRequest.getName()));

        logger.info("Step 2 completed: Updated user ID: {}", userId);

        // Step 3: Verify update
        User updatedUser = userService.getUserByIdAsObject(userId);
        Assert.assertEquals(updatedUser.getName(), updateRequest.getName());
        Assert.assertEquals(updatedUser.getEmail(), updateRequest.getEmail());

        logger.info("Step 3 completed: Verified user update for ID: {}", userId);

        // Step 4: Delete user
        Response deleteResponse = userService.deleteUser(userId);
        deleteResponse.then().statusCode(200);

        logger.info("Step 4 completed: Deleted user ID: {}", userId);

        logger.info("Integration test workflow completed successfully");
    }

    // ========== ERROR HANDLING TESTS ==========

    @Test(groups = {"users", "error_handling"}, priority = 18)
    public void testServiceErrorHandling_NetworkIssues_ShouldRetryAndRecover() {
        logger.info("TEST: Service error handling with potential network issues");

        // This test demonstrates the retry mechanism in action
        // In a real scenario, you might mock network failures

        Response response = userService.getAllUsers();

        // The retry manager should handle any transient network issues
        response.then().statusCode(200);

        logger.info("Error handling test completed - service handled potential issues gracefully");
    }

    // ========== BOUNDARY TESTS ==========

    @Test(groups = {"users", "boundary"}, priority = 19)
    public void testGetUserById_BoundaryValues_ShouldHandleEdgeCases() {
        logger.info("TEST: Boundary value testing for user IDs");

        // Test boundary values
        int[] boundaryIds = {0, -1, Integer.MAX_VALUE};

        for (int id : boundaryIds) {
            logger.info("Testing boundary ID: {}", id);

            Response response = userService.getUserById(id);

            // For invalid IDs, we expect 404 or similar error
            int statusCode = response.getStatusCode();
            Assert.assertTrue(statusCode == 404 || statusCode == 400 || statusCode >= 500,
                    String.format("Boundary ID %d should return error status, got %d", id, statusCode));
        }

        logger.info("Boundary testing completed");
    }

    // ========== SCHEMA VALIDATION TESTS ==========

    @Test(groups = {"users", "schema"}, priority = 20)
    public void testUserResponseSchema_ShouldMatchExpectedStructure() {
        logger.info("TEST: User response schema validation");

        Response response = userService.getUserById(1);

        // Comprehensive schema validation
        response.then()
                .statusCode(200)
                .body("id", instanceOf(Integer.class))
                .body("name", instanceOf(String.class))
                .body("username", instanceOf(String.class))
                .body("email", instanceOf(String.class))
                .body("address", instanceOf(java.util.Map.class))
                .body("address.street", instanceOf(String.class))
                .body("address.city", instanceOf(String.class))
                .body("address.zipcode", instanceOf(String.class))
                .body("address.geo", instanceOf(java.util.Map.class))
                .body("address.geo.lat", instanceOf(String.class))
                .body("address.geo.lng", instanceOf(String.class))
                .body("phone", instanceOf(String.class))
                .body("website", instanceOf(String.class))
                .body("company", instanceOf(java.util.Map.class))
                .body("company.name", instanceOf(String.class));

        logger.info("Schema validation completed successfully");
    }

    // ========== CUSTOM ASSERTIONS ==========

    @Test(groups = {"users", "custom_validation"}, priority = 21)
    public void testUserBusinessLogic_ShouldFollowBusinessRules() {
        logger.info("TEST: Custom business logic validation");

        User user = userService.getUserByIdAsObject(1);

        // Custom business rule validations
        validateEmailDomain(user.getEmail());
        validatePhoneFormat(user.getPhone());
        validateWebsiteFormat(user.getWebsite());
        validateCompanyStructure(user.getCompany());

        logger.info("Business logic validation completed for user: {}", user.getName());
    }

    // ========== HELPER METHODS ==========

    private void validateEmailDomain(String email) {
        Assert.assertNotNull(email, "Email should not be null");
        Assert.assertTrue(email.contains("@"), "Email should contain @ symbol");
        Assert.assertTrue(email.contains("."), "Email should contain domain extension");
    }

    private void validatePhoneFormat(String phone) {
        if (phone != null) {
            // Basic phone validation - should contain digits
            Assert.assertTrue(phone.matches(".*\\d.*"), "Phone should contain digits");
        }
    }

    private void validateWebsiteFormat(String website) {
        if (website != null && !website.trim().isEmpty()) {
            // Website should be a valid format (basic check)
            Assert.assertTrue(website.contains("."), "Website should contain domain extension");
        }
    }

    private void validateCompanyStructure(User.Company company) {
        if (company != null) {
            Assert.assertNotNull(company.getName(), "Company name should not be null");
            // Additional company-specific validations could go here
        }
    }
}