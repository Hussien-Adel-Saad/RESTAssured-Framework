package com.api.models.builders;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * A generic TestDataBuilder that uses reflection to create objects.
 * This is useful for simple POJOs or when you don't want to create a custom builder for every class.
 * For complex objects with validation logic, custom builders are still recommended.
 *
 * @param <T> the type of object being built
 */
public class GenericTestDataBuilder<T> extends AbstractTestDataBuilder<T> {

    private static final Logger logger = LogManager.getLogger(GenericTestDataBuilder.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final Class<T> targetType;

    public GenericTestDataBuilder(Class<T> targetType) {
        this.targetType = targetType;
    }

    @Override
    public T build() {
        try {
            // First try Jackson deserialization (handles complex nested objects well)
            try {
                String json = objectMapper.writeValueAsString(properties);
                return objectMapper.readValue(json, targetType);
            } catch (Exception jacksonException) {
                logger.debug("Jackson deserialization failed, falling back to reflection: {}",
                        jacksonException.getMessage());

                // Fallback to reflection-based object creation
                return createWithReflection();
            }
        } catch (Exception e) {
            logger.error("Failed to build object of type {}: {}", targetType.getSimpleName(), e.getMessage());
            throw new TestDataBuildException("Failed to build object of type " + targetType.getSimpleName(), e);
        }
    }

    /**
     * Reflection-based object creation as fallback
     */
    private T createWithReflection() throws Exception {
        try {
            // Try to find a no-arg constructor first
            Constructor<T> constructor = targetType.getDeclaredConstructor();
            constructor.setAccessible(true);
            T instance = constructor.newInstance();

            // Use setter methods to populate properties
            populateWithSetters(instance);

            return instance;
        } catch (NoSuchMethodException e) {
            // If no no-arg constructor, try to find a builder pattern
            return createUsingBuilderPattern();
        }
    }

    /**
     * Populate object using setter methods
     */
    private void populateWithSetters(T instance) throws Exception {
        for (Map.Entry<String, Object> entry : properties.entrySet()) {
            String propertyName = entry.getKey();
            Object value = entry.getValue();

            String setterName = "set" + capitalize(propertyName);
            try {
                Method setter = findSetterMethod(instance.getClass(), setterName, value.getClass());
                if (setter != null) {
                    setter.setAccessible(true);
                    setter.invoke(instance, value);
                }
            } catch (Exception e) {
                logger.debug("Could not find setter {} for property {}: {}",
                        setterName, propertyName, e.getMessage());
            }
        }
    }

    /**
     * Find appropriate setter method, handling primitive types and inheritance
     */
    private Method findSetterMethod(Class<?> clazz, String methodName, Class<?> valueType) {
        for (Method method : clazz.getDeclaredMethods()) {
            if (method.getName().equals(methodName) && method.getParameterCount() == 1) {
                Class<?> paramType = method.getParameterTypes()[0];

                // Check exact match or assignability
                if (paramType.equals(valueType) || paramType.isAssignableFrom(valueType)) {
                    return method;
                }

                // Handle primitive types
                if (paramType.isPrimitive() && isWrapperType(valueType, paramType)) {
                    return method;
                }
            }
        }
        return null;
    }

    /**
     * Check if value type is wrapper for primitive type
     */
    private boolean isWrapperType(Class<?> valueType, Class<?> primitiveType) {
        if (primitiveType == int.class) return valueType == Integer.class;
        if (primitiveType == long.class) return valueType == Long.class;
        if (primitiveType == boolean.class) return valueType == Boolean.class;
        if (primitiveType == double.class) return valueType == Double.class;
        if (primitiveType == float.class) return valueType == Float.class;
        if (primitiveType == char.class) return valueType == Character.class;
        if (primitiveType == byte.class) return valueType == Byte.class;
        if (primitiveType == short.class) return valueType == Short.class;
        return false;
    }

    /**
     * Attempt to use builder pattern if available
     */
    private T createUsingBuilderPattern() throws Exception {
        // Look for builder() method
        try {
            Method builderMethod = targetType.getMethod("builder");
            Object builder = builderMethod.invoke(null);

            // Apply properties to builder
            for (Map.Entry<String, Object> entry : properties.entrySet()) {
                String propertyName = entry.getKey();
                Object value = entry.getValue();

                String withMethodName = withMethodName(propertyName);
                try {
                    Method withMethod = findBuilderMethod(builder.getClass(), withMethodName, value.getClass());
                    if (withMethod != null) {
                        withMethod.invoke(builder, value);
                    }
                } catch (Exception e) {
                    logger.debug("Could not find builder method {} for property {}: {}",
                            withMethodName, propertyName, e.getMessage());
                }
            }

            // Call build() method
            Method buildMethod = builder.getClass().getMethod("build");
            @SuppressWarnings("unchecked")
            T result = (T) buildMethod.invoke(builder);
            return result;

        } catch (NoSuchMethodException e) {
            throw new TestDataBuildException(
                    "No suitable constructor or builder found for type " + targetType.getSimpleName() +
                    ". Consider creating a custom TestDataBuilder.", e);
        }
    }

    /**
     * Find builder method (withXxx)
     */
    private Method findBuilderMethod(Class<?> builderClass, String methodName, Class<?> valueType) {
        for (Method method : builderClass.getMethods()) {
            if (method.getName().equals(methodName) && method.getParameterCount() == 1) {
                Class<?> paramType = method.getParameterTypes()[0];
                if (paramType.equals(valueType) || paramType.isAssignableFrom(valueType)) {
                    return method;
                }
            }
        }
        return null;
    }

    private String withMethodName(String propertyName) {
        return "with" + capitalize(propertyName);
    }

    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return str;
        return Character.toUpperCase(str.charAt(0)) + str.substring(1);
    }

    /**
     * Exception for test data building failures
     */
    public static class TestDataBuildException extends RuntimeException {
        public TestDataBuildException(String message) {
            super(message);
        }

        public TestDataBuildException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}