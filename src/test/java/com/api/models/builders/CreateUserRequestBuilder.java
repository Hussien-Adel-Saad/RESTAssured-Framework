package com.api.models.builders;

import com.api.models.requests.CreateUserRequest;
import com.api.models.requests.CreateUserRequest.AddressRequest;
import com.api.models.requests.CreateUserRequest.CompanyRequest;
import com.api.models.requests.CreateUserRequest.GeoRequest;
import com.api.utils.DataManager;

import java.util.Map;

/**
 * TestDataBuilder implementation for CreateUserRequest
 */
public class CreateUserRequestBuilder extends AbstractTestDataBuilder<CreateUserRequest> {

    @Override
    public CreateUserRequest build() {
        DataManager dataManager = DataManager.getInstance();

        // Auto-generate required properties if missing
        if (!properties.containsKey("name")) {
            withProperty("name", dataManager.generateRandomName());
        }
        if (!properties.containsKey("email")) {
            withProperty("email", dataManager.generateRandomEmail());
        }

        // Build the nested objects first
        GeoRequest geo = new GeoRequest(
                getProperty("geo.lat", "0.0"),
                getProperty("geo.lng", "0.0")
        );

        AddressRequest address = AddressRequest.builder()
                .street(getProperty("address.street", "123 Main St"))
                .suite(getProperty("address.suite", "Apt 1"))
                .city(getProperty("address.city", "Anytown"))
                .zipcode(getProperty("address.zipcode", "12345"))
                .geo(geo)
                .build();

        CompanyRequest company = CompanyRequest.builder()
                .name(getProperty("company.name", "Test Company"))
                .catchPhrase(getProperty("company.catchPhrase", "Test Catch Phrase"))
                .bs(getProperty("company.bs", "Test Business"))
                .build();

        // Build and return the main request object
        return CreateUserRequest.builder()
                .name(getRequiredProperty("name"))
                .username(getProperty("username", "testuser"))
                .email(getRequiredProperty("email"))
                .address(address)
                .phone(getProperty("phone", "1-555-123-4567"))
                .website(getProperty("website", "example.com"))
                .company(company)
                .build();
    }

    // Fluent convenience methods
    public CreateUserRequestBuilder withName(String name) {
        return (CreateUserRequestBuilder) withProperty("name", name);
    }

    public CreateUserRequestBuilder withEmail(String email) {
        return (CreateUserRequestBuilder) withProperty("email", email);
    }

    public CreateUserRequestBuilder withUsername(String username) {
        return (CreateUserRequestBuilder) withProperty("username", username);
    }

    public CreateUserRequestBuilder withAddress(String street, String city, String zipcode) {
        return (CreateUserRequestBuilder) withProperties(Map.of(
                "address.street", street,
                "address.city", city,
                "address.zipcode", zipcode
        ));
    }
}
