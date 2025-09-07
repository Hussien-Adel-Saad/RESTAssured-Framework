package com.api.models.responses;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * User response model with immutable design.
 * Maps to JSON response from user-related endpoints.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class User {

    @JsonProperty("id")
    private Integer id;

    @JsonProperty("name")
    private String name;

    @JsonProperty("username")
    private String username;

    @JsonProperty("email")
    private String email;

    @JsonProperty("address")
    private Address address;

    @JsonProperty("phone")
    private String phone;

    @JsonProperty("website")
    private String website;

    @JsonProperty("company")
    private Company company;

    // Default constructor for Jackson
    public User() {}

    // Getters
    public Integer getId() { return id; }
    public String getName() { return name; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public Address getAddress() { return address; }
    public String getPhone() { return phone; }
    public String getWebsite() { return website; }
    public Company getCompany() { return company; }

    // Setters for Jackson deserialization
    public void setId(Integer id) { this.id = id; }
    public void setName(String name) { this.name = name; }
    public void setUsername(String username) { this.username = username; }
    public void setEmail(String email) { this.email = email; }
    public void setAddress(Address address) { this.address = address; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setWebsite(String website) { this.website = website; }
    public void setCompany(Company company) { this.company = company; }

    @Override
    public String toString() {
        return "User{" +
               "id=" + id +
               ", name='" + name + '\'' +
               ", username='" + username + '\'' +
               ", email='" + email + '\'' +
               ", phone='" + phone + '\'' +
               ", website='" + website + '\'' +
               '}';
    }

    /**
     * Address nested class
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Address {
        @JsonProperty("street")
        private String street;

        @JsonProperty("suite")
        private String suite;

        @JsonProperty("city")
        private String city;

        @JsonProperty("zipcode")
        private String zipcode;

        @JsonProperty("geo")
        private Geo geo;

        public Address() {}

        // Getters
        public String getStreet() { return street; }
        public String getSuite() { return suite; }
        public String getCity() { return city; }
        public String getZipcode() { return zipcode; }
        public Geo getGeo() { return geo; }

        // Setters
        public void setStreet(String street) { this.street = street; }
        public void setSuite(String suite) { this.suite = suite; }
        public void setCity(String city) { this.city = city; }
        public void setZipcode(String zipcode) { this.zipcode = zipcode; }
        public void setGeo(Geo geo) { this.geo = geo; }

        @Override
        public String toString() {
            return "Address{" +
                   "street='" + street + '\'' +
                   ", suite='" + suite + '\'' +
                   ", city='" + city + '\'' +
                   ", zipcode='" + zipcode + '\'' +
                   '}';
        }
    }

    /**
     * Geographic coordinates nested class
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Geo {
        @JsonProperty("lat")
        private String lat;

        @JsonProperty("lng")
        private String lng;

        public Geo() {}

        public String getLat() { return lat; }
        public String getLng() { return lng; }

        public void setLat(String lat) { this.lat = lat; }
        public void setLng(String lng) { this.lng = lng; }

        @Override
        public String toString() {
            return "Geo{lat='" + lat + "', lng='" + lng + "'}";
        }
    }

    /**
     * Company nested class
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Company {
        @JsonProperty("name")
        private String name;

        @JsonProperty("catchPhrase")
        private String catchPhrase;

        @JsonProperty("bs")
        private String bs;

        public Company() {}

        public String getName() { return name; }
        public String getCatchPhrase() { return catchPhrase; }
        public String getBs() { return bs; }

        public void setName(String name) { this.name = name; }
        public void setCatchPhrase(String catchPhrase) { this.catchPhrase = catchPhrase; }
        public void setBs(String bs) { this.bs = bs; }

        @Override
        public String toString() {
            return "Company{" +
                   "name='" + name + '\'' +
                   ", catchPhrase='" + catchPhrase + '\'' +
                   ", bs='" + bs + '\'' +
                   '}';
        }
    }
}