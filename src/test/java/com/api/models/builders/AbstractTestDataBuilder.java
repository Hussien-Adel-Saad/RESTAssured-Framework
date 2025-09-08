package com.api.models.builders;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Abstract base implementation of TestDataBuilder that provides common functionality.
 * Specific builders should extend this class.
 *
 * @param <T> the type of object being built
 */
public abstract class AbstractTestDataBuilder<T> implements TestDataBuilder<T> {

    protected Map<String, Object> properties;

    protected AbstractTestDataBuilder() {
        this.properties = new HashMap<>();
    }

    @Override
    public TestDataBuilder<T> withProperty(String key, Object value) {
        properties.put(key, value);
        return this;
    }

    @Override
    public TestDataBuilder<T> withProperties(Map<String, Object> properties) {
        this.properties.putAll(properties);
        return this;
    }

    @Override
    public TestDataBuilder<T> with(Consumer<TestDataBuilder<T>> configurator) {
        configurator.accept(this);
        return this;
    }

    /**
     * Get a property value with type safety
     */
    @SuppressWarnings("unchecked")
    protected <V> V getProperty(String key, V defaultValue) {
        return (V) properties.getOrDefault(key, defaultValue);
    }

    /**
     * Get a required property value
     */
    @SuppressWarnings("unchecked")
    protected <V> V getRequiredProperty(String key) {
        V value = (V) properties.get(key);
        if (value == null) {
            throw new IllegalStateException("Required property not set: " + key);
        }
        return value;
    }

    /**
     * Clear all properties (useful for reuse)
     */
    public void reset() {
        properties.clear();
    }
}