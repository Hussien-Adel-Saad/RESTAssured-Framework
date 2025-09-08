package com.api.models.builders;

import com.api.models.requests.UpdateUserRequest;
import com.api.utils.DataManager;

import java.util.Map;

/**
 * TestDataBuilder implementation for UpdateUserRequest
 */
public class UpdateUserRequestBuilder extends AbstractTestDataBuilder<UpdateUserRequest> {

    @Override
    public UpdateUserRequest build() {
        DataManager dataManager = DataManager.getInstance();

        // Auto-generate required properties if missing
        if (!properties.containsKey("name")) {
            withProperty("name", dataManager.generateRandomName());
        }
        if (!properties.containsKey("email")) {
            withProperty("email", dataManager.generateRandomEmail());
        }

        // Build and return the main request object
        return UpdateUserRequest.builder()
                .name(getRequiredProperty("name"))
                .username(getProperty("username", "testuser"))
                .email(getRequiredProperty("email"))
                .phone(getProperty("phone", "1-555-123-4567"))
                .website(getProperty("website", "example.com"))
                .build();
    }

    // Fluent convenience methods
    public UpdateUserRequestBuilder withName(String name) {
        return (UpdateUserRequestBuilder) withProperty("name", name);
    }

    public UpdateUserRequestBuilder withEmail(String email) {
        return (UpdateUserRequestBuilder) withProperty("email", email);
    }

    public UpdateUserRequestBuilder withUsername(String username) {
        return (UpdateUserRequestBuilder) withProperty("username", username);
    }

    public UpdateUserRequestBuilder withPhone(String phone) {
        return (UpdateUserRequestBuilder) withProperty("phone", phone);
    }

    public UpdateUserRequestBuilder withWebsite(String website) {
        return (UpdateUserRequestBuilder) withProperty("website", website);
    }

    // Optional: bulk properties
    public UpdateUserRequestBuilder withProperties(Map<String, Object> props) {
        props.forEach(this::withProperty);
        return this;
    }
}
