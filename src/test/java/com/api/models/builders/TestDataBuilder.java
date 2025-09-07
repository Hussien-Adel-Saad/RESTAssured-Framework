package com.api.models.builders;


import java.util.Map;
import java.util.function.Consumer;

/**
 * Interface for building test data objects with fluent API support.
 * Provides a consistent way to create test data with customizable properties.
 *
 * @param <T> the type of object being built
 */
public interface TestDataBuilder<T> {

    /**
     * Build the final object with the configured properties
     */
    T build();

    /**
     * Set a specific property for the object being built
     */
    TestDataBuilder<T> withProperty(String key, Object value);

    /**
     * Set multiple properties at once
     */
    TestDataBuilder<T> withProperties(Map<String, Object> properties);

    /**
     * Apply custom configuration to the builder
     */
    TestDataBuilder<T> with(Consumer<TestDataBuilder<T>> configurator);

    /**
     * Create a new instance of the builder
     */
    static <T> TestDataBuilder<T> of(Class<T> type) {
        return new GenericTestDataBuilder<>(type);
    }
}