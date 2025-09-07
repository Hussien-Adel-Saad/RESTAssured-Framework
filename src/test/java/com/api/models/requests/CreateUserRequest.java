package com.api.models.requests;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Create User request model with Builder pattern.
 * Used for POST /users endpoint.
 */
public class CreateUserRequest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("username")
    private String username;

    @JsonProperty("email")
    private String email;

    @JsonProperty("address")
    private AddressRequest address;

    @JsonProperty("phone")
    private String phone;

    @JsonProperty("website")
    private String website;

    @JsonProperty("company")
    private CompanyRequest company;

    // Private constructor for builder pattern
    private CreateUserRequest(Builder builder) {
        this.name = builder.name;
        this.username = builder.username;
        this.email = builder.email;
        this.address = builder.address;
        this.phone = builder.phone;
        this.website = builder.website;
        this.company = builder.company;
    }

    // Default constructor for Jackson
    public CreateUserRequest() {}

    // Getters
    public String getName() { return name; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public AddressRequest getAddress() { return address; }
    public String getPhone() { return phone; }
    public String getWebsite() { return website; }
    public CompanyRequest getCompany() { return company; }

    // Builder Pattern Implementation
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String name;
        private String username;
        private String email;
        private AddressRequest address;
        private String phone;
        private String website;
        private CompanyRequest company;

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

        public Builder address(AddressRequest address) {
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

        public Builder company(CompanyRequest company) {
            this.company = company;
            return this;
        }

        public CreateUserRequest build() {
            validateRequired();
            return new CreateUserRequest(this);
        }

        private void validateRequired() {
            if (name == null || name.trim().isEmpty()) {
                throw new IllegalArgumentException("Name is required");
            }
            if (email == null || email.trim().isEmpty()) {
                throw new IllegalArgumentException("Email is required");
            }
            if (!email.matches("^[A-Za-z0-9+_.-]+@(.+)$")) {
                throw new IllegalArgumentException("Invalid email format");
            }
        }
    }

    @Override
    public String toString() {
        return "CreateUserRequest{" +
               "name='" + name + '\'' +
               ", username='" + username + '\'' +
               ", email='" + email + '\'' +
               '}';
    }

    /**
     * Address request nested class
     */
    public static class AddressRequest {
        @JsonProperty("street")
        private String street;

        @JsonProperty("suite")
        private String suite;

        @JsonProperty("city")
        private String city;

        @JsonProperty("zipcode")
        private String zipcode;

        @JsonProperty("geo")
        private GeoRequest geo;

        private AddressRequest(AddressBuilder builder) {
            this.street = builder.street;
            this.suite = builder.suite;
            this.city = builder.city;
            this.zipcode = builder.zipcode;
            this.geo = builder.geo;
        }

        public AddressRequest() {}

        public String getStreet() { return street; }
        public String getSuite() { return suite; }
        public String getCity() { return city; }
        public String getZipcode() { return zipcode; }
        public GeoRequest getGeo() { return geo; }

        public static AddressBuilder builder() {
            return new AddressBuilder();
        }

        public static class AddressBuilder {
            private String street;
            private String suite;
            private String city;
            private String zipcode;
            private GeoRequest geo;

            public AddressBuilder street(String street) {
                this.street = street;
                return this;
            }

            public AddressBuilder suite(String suite) {
                this.suite = suite;
                return this;
            }

            public AddressBuilder city(String city) {
                this.city = city;
                return this;
            }

            public AddressBuilder zipcode(String zipcode) {
                this.zipcode = zipcode;
                return this;
            }

            public AddressBuilder geo(GeoRequest geo) {
                this.geo = geo;
                return this;
            }

            public AddressRequest build() {
                return new AddressRequest(this);
            }
        }

        @Override
        public String toString() {
            return "AddressRequest{" +
                   "street='" + street + '\'' +
                   ", city='" + city + '\'' +
                   ", zipcode='" + zipcode + '\'' +
                   '}';
        }
    }

    /**
     * Geographic coordinates request nested class
     */
    public static class GeoRequest {
        @JsonProperty("lat")
        private String lat;

        @JsonProperty("lng")
        private String lng;

        public GeoRequest() {}

        public GeoRequest(String lat, String lng) {
            this.lat = lat;
            this.lng = lng;
        }

        public String getLat() { return lat; }
        public String getLng() { return lng; }

        @Override
        public String toString() {
            return "GeoRequest{lat='" + lat + "', lng='" + lng + "'}";
        }
    }

    /**
     * Company request nested class
     */
    public static class CompanyRequest {
        @JsonProperty("name")
        private String name;

        @JsonProperty("catchPhrase")
        private String catchPhrase;

        @JsonProperty("bs")
        private String bs;

        private CompanyRequest(CompanyBuilder builder) {
            this.name = builder.name;
            this.catchPhrase = builder.catchPhrase;
            this.bs = builder.bs;
        }

        public CompanyRequest() {}

        public String getName() { return name; }
        public String getCatchPhrase() { return catchPhrase; }
        public String getBs() { return bs; }

        public static CompanyBuilder builder() {
            return new CompanyBuilder();
        }

        public static class CompanyBuilder {
            private String name;
            private String catchPhrase;
            private String bs;

            public CompanyBuilder name(String name) {
                this.name = name;
                return this;
            }

            public CompanyBuilder catchPhrase(String catchPhrase) {
                this.catchPhrase = catchPhrase;
                return this;
            }

            public CompanyBuilder bs(String bs) {
                this.bs = bs;
                return this;
            }

            public CompanyRequest build() {
                return new CompanyRequest(this);
            }
        }

        @Override
        public String toString() {
            return "CompanyRequest{name='" + name + "', catchPhrase='" + catchPhrase + "'}";
        }
    }
}