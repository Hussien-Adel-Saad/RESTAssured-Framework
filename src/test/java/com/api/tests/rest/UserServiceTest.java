package com.api.tests.rest;

import com.api.models.builders.CreateUserRequestBuilder;

import com.api.models.builders.UpdateUserRequestBuilder;
import com.api.models.requests.CreateUserRequest;
import com.api.models.requests.UpdateUserRequest;
import com.api.models.responses.User;
import com.api.services.rest.UserService;
import com.api.utils.DataManager;
import io.restassured.response.Response;
import org.testng.Assert;
import org.testng.annotations.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;

public class UserServiceTest {

    private static final Logger logger = LogManager.getLogger(UserServiceTest.class);

    private UserService userService;
    private DataManager dataManager;

    @BeforeClass
    public void setUpClass() {
        logger.info("Setting up UserServiceTest class");

        userService = new UserService();
        dataManager = DataManager.getInstance();

        // Register custom builders
        dataManager.registerDataBuilder(CreateUserRequest.class, new CreateUserRequestBuilder());
    }

    @AfterClass
    public void tearDownClass() {
        logger.info("Tearing down UserServiceTest class");
        dataManager.cleanupMarkedData();
    }

    @AfterMethod
    public void tearDown() {
        dataManager.cleanupThreadData();
    }

    // ========== POSITIVE TESTS ==========

    @Test(groups = {"users", "post"}, priority = 1)
    public void testCreateUser_ValidData_ShouldCreateUser() {
        logger.info("TEST: Create user with valid data");
        CreateUserRequest userRequest = new CreateUserRequestBuilder()
                .withName("Frank Johnson")
                .withEmail("frank.johnson@example.com")
                .withUsername("frankJ")
                .withAddress("456 Elm St", "Metropolis", "54321")
                .withProperty("phone", "1-800-555-6789") // optional custom property
                .withProperty("website", "frankjohnson.com") // optional
                .withProperty("company.name", "Frank Corp") // nested property
                .withProperty("company.catchPhrase", "Innovation at its Best")
                .withProperty("company.bs", "Enterprise Solutions")
                .withProperty("geo.lat", "40.7128")
                .withProperty("geo.lng", "-74.0060")
                .build();


        // Use DataManager with registered builder
//        CreateUserRequest userRequest = dataManager.generateTestData(CreateUserRequest.class);

        Response response = userService.createUser(userRequest);
        System.out.println(response.asString());

        response.then()
                .statusCode(201)
                .contentType("application/json")
                .body("name", equalTo(userRequest.getName()))
                .body("email", equalTo(userRequest.getEmail()));

        User createdUser = response.as(User.class);
        Assert.assertNotNull(createdUser.getId(), "Created user must have an ID");

        logger.info("User created successfully: {} ({})", createdUser.getName(), createdUser.getEmail());
    }

    @Test(groups = {"users", "put"}, priority = 2)
    public void testUpdateUser_ValidData_ShouldUpdateUser() {
        logger.info("TEST: Update user with valid data");

//        // Step 1: Create user
//        CreateUserRequest userRequest = new CreateUserRequestBuilder()
//                .withName("Frank Johnson")
//                .withEmail("frank.johnson@example.com")
//                .build();
//
//        User createdUser = userService.createUser(userRequest).as(User.class);
//        logger.info("Created user: {}", createdUser);
//
//        // Step 2: Prepare update
//        UpdateUserRequest updateRequest = new UpdateUserRequestBuilder()
//                .withName("Updated Name")
//                .withEmail("updated.email@example.com")
//                .build();
//
//        // Step 3: Execute update
//        Response response = userService.updateUser(createdUser.getId(), updateRequest);

        UpdateUserRequest updateRequest = new UpdateUserRequestBuilder()
                .withName("Updated Name")
                .withEmail("updated.email@example.com")
                .build();

        Response response = userService.updateUser(1, updateRequest); // always user ID 1
        response.then().statusCode(200);


        // Step 4: Assertions with Allure-friendly display
        response.then()
                .statusCode(200)
                .body("id", equalTo(1))
                .body("name", equalTo(updateRequest.getName()))
                .body("email", equalTo(updateRequest.getEmail()));

        User updatedUser = response.as(User.class);
        Assert.assertEquals(updatedUser.getName(), updateRequest.getName());
        Assert.assertEquals(updatedUser.getEmail(), updateRequest.getEmail());

        logger.info("User updated successfully: {}", updatedUser.getName());
    }


    @Test(groups = {"users", "patch"}, priority = 3)
    public void testPatchUser_PartialUpdate_ShouldUpdateFields() {
        logger.info("TEST: Patch user partial update");

        CreateUserRequest userRequest = dataManager.generateTestData(CreateUserRequest.class);
        User createdUser = userService.createUser(userRequest).as(User.class);

        UpdateUserRequest patchRequest = dataManager.generateTestData(UpdateUserRequest.class,
                Map.of("name", "Patched Name"));

        Response response = userService.patchUser(createdUser.getId(), patchRequest);

        response.then()
                .statusCode(200)
                .body("name", equalTo(patchRequest.getName()));

        User patchedUser = response.as(User.class);
        Assert.assertEquals(patchedUser.getName(), patchRequest.getName());

        logger.info("User patched successfully: {}", patchedUser.getName());
    }

    @Test(groups = {"users", "delete"}, priority = 4)
    public void testDeleteUser_ShouldDeleteUser() {
        logger.info("TEST: Delete user");

        CreateUserRequest userRequest = dataManager.generateTestData(CreateUserRequest.class);
        User createdUser = userService.createUser(userRequest).as(User.class);

        Response response = userService.deleteUser(createdUser.getId());

        response.then().statusCode(200);

        logger.info("User deleted successfully, ID: {}", createdUser.getId());
    }

    @Test(groups = {"users", "get"}, priority = 5)
    public void testGetUserById_ShouldReturnUser() {
        logger.info("TEST: Get user by ID");

        CreateUserRequest userRequest = dataManager.generateTestData(CreateUserRequest.class);
        User createdUser = userService.createUser(userRequest).as(User.class);

        Response response = userService.getUserById(createdUser.getId());

        response.then()
                .statusCode(200)
                .body("id", equalTo(createdUser.getId()))
                .body("name", equalTo(createdUser.getName()));

        logger.info("Successfully retrieved user: {}", createdUser.getName());
    }
}
