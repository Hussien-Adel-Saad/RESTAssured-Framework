package com.api.models.requests;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Update User request model with Builder pattern.
 * Used for PUT/PATCH /users/{id} endpoints.
 * All fields are optional for partial updates.
 */
public class UpdateUserRequest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("username")
    private String username;

    @JsonProperty("email")
    private String email;

    @JsonProperty("address")
    private CreateUserRequest.AddressRequest address;

    @JsonProperty("phone")
    private String phone;

    @JsonProperty("website")
    private String website;

    @JsonProperty("company")
    private CreateUserRequest.CompanyRequest company;

    // Private constructor for builder pattern
    private UpdateUserRequest(Builder builder) {
        this.name = builder.name;
        this.username = builder.username;
        this.email = builder.email;
        this.address = builder.address;
        this.phone = builder.phone;
        this.website = builder.website;
        this.company = builder.company;
    }

    // Default constructor for Jackson
    public UpdateUserRequest() {
    }

    // Getters
    public String getName() {
        return name;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public CreateUserRequest.AddressRequest getAddress() {
        return address;
    }

    public String getPhone() {
        return phone;
    }

    public String getWebsite() {
        return website;
    }

    public CreateUserRequest.CompanyRequest getCompany() {
        return company;
    }

    // Builder Pattern Implementation
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String name;
        private String username;
        private String email;
        private CreateUserRequest.AddressRequest address;
        private String phone;
        private String website;
        private CreateUserRequest.CompanyRequest company;

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder username(String username) {
            this.username = username;
            return this;
        }

        public Builder email(String email) {
            this.email = email;
            return this;
        }

        public Builder address(CreateUserRequest.AddressRequest address) {
            this.address = address;
            return this;
        }

        public Builder phone(String phone) {
            this.phone = phone;
            return this;
        }

        public Builder website(String website) {
            this.website = website;
            return this;
        }

        public Builder company(CreateUserRequest.CompanyRequest company) {
            this.company = company;
            return this;
        }

        public UpdateUserRequest build() {
            validateFields();
            return new UpdateUserRequest(this);
        }

        private void validateFields() {
            // Email validation if provided
            if (email != null && !email.trim().isEmpty() && !email.matches("^[A-Za-z0-9+_.-]+@(.+)$")) {
                throw new IllegalArgumentException("Invalid email format");
            }
        }
    }

    @Override
    public String toString() {
        return "UpdateUserRequest{" +
               "name='" + name + '\'' +
               ", username='" + username + '\'' +
               ", email='" + email + '\'' +
               '}';
    }
}