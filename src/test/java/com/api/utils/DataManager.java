package com.api.utils;

import com.api.models.builders.CreateUserRequestBuilder;
import com.api.models.builders.TestDataBuilder;
import com.api.models.requests.CreateUserRequest;
import com.api.models.requests.UpdateUserRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Advanced Data Management System for Phase 2.
 * Provides comprehensive test data lifecycle management, external data source integration,
 * dynamic data generation, and thread-safe data isolation for parallel execution.
 */
public class DataManager {

    private static final Logger logger = LogManager.getLogger(DataManager.class);
    private static volatile DataManager instance;

    // Configuration and utilities
    private final EnhancedConfigManager configManager;
    private final ObjectMapper objectMapper;

    // Data storage with thread isolation
    private final ConcurrentHashMap<String, Object> globalDataStore;
    private final ThreadLocal<Map<String, Object>> threadLocalData;
    private final ConcurrentHashMap<String, DataProvider> dataProviders;

    // Data lifecycle tracking
    private final ConcurrentHashMap<String, DataLifecycle> dataLifecycles;
    private final Set<String> markedForCleanup;

    // Test data builders registry
    private final Map<Class<?>, TestDataBuilder<?>> dataBuilders;

    // Data generation counters
    private final AtomicInteger userIdCounter;
    private final AtomicInteger orderIdCounter;
    private final AtomicInteger sessionCounter;

    private DataManager() {
        this.configManager = EnhancedConfigManager.getInstance();
        this.objectMapper = new ObjectMapper();
        this.globalDataStore = new ConcurrentHashMap<>();
        this.threadLocalData = new ThreadLocal<>();
        this.dataProviders = new ConcurrentHashMap<>();
        this.dataLifecycles = new ConcurrentHashMap<>();
        this.markedForCleanup = ConcurrentHashMap.newKeySet();
        this.dataBuilders = new ConcurrentHashMap<>();

        // Initialize counters with random starting points to avoid conflicts
        this.userIdCounter = new AtomicInteger(ThreadLocalRandom.current().nextInt(1000, 9999));
        this.orderIdCounter = new AtomicInteger(ThreadLocalRandom.current().nextInt(10000, 99999));
        this.sessionCounter = new AtomicInteger(1);

        initializeDataManager();
    }

    public static DataManager getInstance() {
        if (instance == null) {
            synchronized (DataManager.class) {
                if (instance == null) {
                    instance = new DataManager();
                }
            }
        }
        return instance;
    }

    /**
     * Initialize data management system
     */
    private void initializeDataManager() {
        logger.info("Initializing Advanced Data Management System");

        // Register built-in data providers
        registerBuiltInDataProviders();

        // Register built-in data builders
        registerBuiltInDataBuilders();

        // Load external data sources if enabled
        loadExternalDataSources();

        // Setup cleanup hooks
        setupCleanupHooks();

        registerDataBuilder(CreateUserRequest.class, new CreateUserRequestBuilder());


        logger.info("Data Management System initialized successfully");
    }

    /**
     * Register built-in data providers
     */
    private void registerBuiltInDataProviders() {
        // CSV Data Provider
        registerDataProvider("csv", new CsvDataProvider());

        // JSON Data Provider
        registerDataProvider("json", new JsonDataProvider());

        // Database Data Provider (if enabled)
        if (configManager.getProperty("testdata.database.enabled", Boolean.class, false)) {
            registerDataProvider("database", new DatabaseDataProvider());
        }

        // External API Data Provider
        if (configManager.getProperty("testdata.api.enabled", Boolean.class, false)) {
            registerDataProvider("api", new ExternalApiDataProvider());
        }

        logger.info("Registered {} data providers", dataProviders.size());
    }

    /**
     * Register built-in data builders
     */
    private void registerBuiltInDataBuilders() {
        // Register data builders for common models
        // Note: These would be implemented based on your specific models
        logger.info("Built-in data builders registration completed");
    }

    /**
     * Load external data sources
     */
    private void loadExternalDataSources() {
        boolean externalEnabled = configManager.getProperty("testdata.external.sources.enabled", Boolean.class, false);

        if (externalEnabled) {
            String dataDirectory = configManager.getProperty("testdata.directory", String.class, "src/test/resources/testdata");
            Path dataDir = Paths.get(dataDirectory);

            if (Files.exists(dataDir)) {
                loadDataFromDirectory(dataDir);
            } else {
                logger.warn("Test data directory not found: {}", dataDirectory);
            }
        }
    }

    /**
     * Load data from directory
     */
    private void loadDataFromDirectory(Path dataDir) {
        try {
            Files.walk(dataDir)
                    .filter(Files::isRegularFile)
                    .forEach(this::loadDataFile);
        } catch (IOException e) {
            logger.error("Failed to load data from directory: {}", dataDir, e);
        }
    }

    /**
     * Load individual data file
     */
    private void loadDataFile(Path filePath) {
        String fileName = filePath.getFileName().toString();
        String extension = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase();

        DataProvider provider = dataProviders.get(extension);
        if (provider != null) {
            try {
                Object data = provider.loadData(filePath);
                String dataKey = fileName.substring(0, fileName.lastIndexOf('.'));
                storeGlobalData(dataKey, data);

                logger.debug("Loaded data from file: {} (key: {})", fileName, dataKey);
            } catch (Exception e) {
                logger.warn("Failed to load data file: {} - {}", fileName, e.getMessage());
            }
        }
    }

    /**
     * Store data globally (shared across threads)
     */
    public void storeGlobalData(String key, Object data) {
        globalDataStore.put(key, data);
        trackDataLifecycle(key, DataLifecycle.Scope.GLOBAL);
        logger.debug("Stored global data: {}", key);
    }

    /**
     * Store data locally (thread-specific)
     */
    public void storeThreadData(String key, Object data) {
        Map<String, Object> threadData = getThreadDataMap();
        threadData.put(key, data);
        trackDataLifecycle(key, DataLifecycle.Scope.THREAD);
        logger.debug("Stored thread data: {} (thread: {})", key, Thread.currentThread().getName());
    }

    /**
     * Get thread-local data map
     */
    private Map<String, Object> getThreadDataMap() {
        Map<String, Object> threadData = threadLocalData.get();
        if (threadData == null) {
            threadData = new ConcurrentHashMap<>();
            threadLocalData.set(threadData);
        }
        return threadData;
    }

    /**
     * Retrieve data with thread isolation support
     */
    @SuppressWarnings("unchecked")
    public <T> T getData(String key, Class<T> type) {
        // Check thread-local data first
        Map<String, Object> threadData = threadLocalData.get();
        if (threadData != null && threadData.containsKey(key)) {
            Object data = threadData.get(key);
            return convertData(data, type);
        }

        // Check global data
        Object data = globalDataStore.get(key);
        if (data != null) {
            return convertData(data, type);
        }

        return null;
    }

    /**
     * Convert data to specified type
     */
    @SuppressWarnings("unchecked")
    private <T> T convertData(Object data, Class<T> type) {
        if (data == null) {
            return null;
        }

        if (type.isAssignableFrom(data.getClass())) {
            return (T) data;
        }

        // JSON conversion for complex objects
        try {
            String json = objectMapper.writeValueAsString(data);
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            logger.warn("Failed to convert data to type {}: {}", type.getSimpleName(), e.getMessage());
            return null;
        }
    }

    /**
     * Generate dynamic test data
     */
    public <T> T generateTestData(Class<T> type) {
        TestDataBuilder<T> builder = getDataBuilder(type);
        if (builder != null) {
            return builder.build();
        }

        // Fallback to generic generation
        return generateGenericTestData(type);
    }

    /**
     * Generate test data with custom properties
     */
    public <T> T generateTestData(Class<T> type, Map<String, Object> properties) {
        TestDataBuilder<T> builder = getDataBuilder(type);
        if (builder != null) {
            return builder.withProperties(properties).build();
        }

        // Fallback to generic generation with properties
        return generateGenericTestData(type, properties);
    }

    /**
     * Get data builder for type
     */
    @SuppressWarnings("unchecked")
    private <T> TestDataBuilder<T> getDataBuilder(Class<T> type) {
        return (TestDataBuilder<T>) dataBuilders.get(type);
    }

    /**
     * Generic test data generation
     */
    private <T> T generateGenericTestData(Class<T> type) {
        return generateGenericTestData(type, Collections.emptyMap());
    }

    /**
     * Generic test data generation with properties
     */
    private <T> T generateGenericTestData(Class<T> type, Map<String, Object> properties) {
        try {
            // Use reflection to create instance
            T instance = type.getDeclaredConstructor().newInstance();

            // Use Jackson to populate properties
            String json = objectMapper.writeValueAsString(properties);
            return objectMapper.readerForUpdating(instance).readValue(json);
        } catch (Exception e) {
            logger.warn("Failed to generate test data for type {}: {}", type.getSimpleName(), e.getMessage());
            return null;
        }
    }

    /**
     * Data generation utilities
     */
    public String generateUniqueId(String prefix) {
        return prefix + "-" + System.currentTimeMillis() + "-" + sessionCounter.incrementAndGet();
    }

    public int generateUniqueUserId() {
        return userIdCounter.incrementAndGet();
    }

    public int generateUniqueOrderId() {
        return orderIdCounter.incrementAndGet();
    }

    public String generateRandomEmail() {
        String[] domains = {"example.com", "test.org", "demo.net"};
        String username = "user" + ThreadLocalRandom.current().nextInt(10000, 99999);
        String domain = domains[ThreadLocalRandom.current().nextInt(domains.length)];
        return username + "@" + domain;
    }

    public String generateRandomName() {
        String[] firstNames = {"John", "Jane", "Alice", "Bob", "Charlie", "Diana", "Eve", "Frank"};
        String[] lastNames = {"Smith", "Johnson", "Williams", "Brown", "Jones", "Garcia", "Miller", "Davis"};

        String firstName = firstNames[ThreadLocalRandom.current().nextInt(firstNames.length)];
        String lastName = lastNames[ThreadLocalRandom.current().nextInt(lastNames.length)];
        return firstName + " " + lastName;
    }

    // === NEWLY ADDED METHODS AND CLASSES ===

    /**
     * Register a data provider for a specific file extension
     */
    public void registerDataProvider(String extension, DataProvider provider) {
        dataProviders.put(extension.toLowerCase(), provider);
        logger.debug("Registered data provider for extension: {}", extension);
    }

    /**
     * Register a test data builder for a specific class
     */
    public <T> void registerDataBuilder(Class<T> type, TestDataBuilder<T> builder) {
        dataBuilders.put(type, builder);
        logger.debug("Registered data builder for type: {}", type.getSimpleName());
    }

    /**
     * Track data lifecycle information
     */
    private void trackDataLifecycle(String key, DataLifecycle.Scope scope) {
        DataLifecycle lifecycle = new DataLifecycle(key, scope, System.currentTimeMillis());
        dataLifecycles.put(key, lifecycle);
    }

    /**
     * Setup cleanup hooks for test execution
     */
    private void setupCleanupHooks() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.info("Shutdown hook triggered - cleaning up data resources");
            cleanupAllData();
        }));
        logger.info("Data cleanup hooks configured");
    }

    /**
     * Cleanup thread-specific data (should be called after each test)
     */
    public void cleanupThreadData() {
        Map<String, Object> threadData = threadLocalData.get();
        if (threadData != null) {
            threadData.clear();
            logger.debug("Cleaned up thread-specific data for thread: {}",
                    Thread.currentThread().getName());
        }
        threadLocalData.remove();
    }

    /**
     * Mark global data for cleanup after tests
     */
    public void markForCleanup(String key) {
        markedForCleanup.add(key);
        logger.debug("Marked data for cleanup: {}", key);
    }

    /**
     * Cleanup marked global data (should be called after test suite)
     */
    public void cleanupMarkedData() {
        markedForCleanup.forEach(key -> {
            globalDataStore.remove(key);
            dataLifecycles.remove(key);
            logger.debug("Cleaned up marked data: {}", key);
        });
        markedForCleanup.clear();
    }

    /**
     * Cleanup all data resources
     */
    public void cleanupAllData() {
        globalDataStore.clear();
        dataLifecycles.clear();
        markedForCleanup.clear();
        threadLocalData.remove();

        userIdCounter.set(ThreadLocalRandom.current().nextInt(1000, 9999));
        orderIdCounter.set(ThreadLocalRandom.current().nextInt(10000, 99999));
        sessionCounter.set(1);

        logger.info("All data resources cleaned up");
    }

    /**
     * Get all global data keys
     */
    public Set<String> getGlobalDataKeys() {
        return new HashSet<>(globalDataStore.keySet());
    }

    /**
     * Get all thread data keys
     */
    public Set<String> getThreadDataKeys() {
        Map<String, Object> threadData = threadLocalData.get();
        return threadData != null ? new HashSet<>(threadData.keySet()) : new HashSet<>();
    }

    /**
     * Get data lifecycle information
     */
    public DataLifecycle getDataLifecycle(String key) {
        return dataLifecycles.get(key);
    }

    /**
     * Data Provider Interface
     */
    public interface DataProvider {
        Object loadData(Path filePath) throws Exception;
    }

    /**
     * CSV Data Provider Implementation
     */
    public static class CsvDataProvider implements DataProvider {
        @Override
        public Object loadData(Path filePath) throws Exception {
            List<Map<String, String>> records = new ArrayList<>();
            try (BufferedReader reader = Files.newBufferedReader(filePath)) {
                String[] headers = reader.readLine().split(",");
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] values = line.split(",(?=([^\"]*\"[^\"]*\")*[^\"]*$)");
                    Map<String, String> record = new HashMap<>();
                    for (int i = 0; i < headers.length && i < values.length; i++) {
                        String value = values[i].trim();
                        // Remove quotes if present
                        if (value.startsWith("\"") && value.endsWith("\"")) {
                            value = value.substring(1, value.length() - 1);
                        }
                        record.put(headers[i].trim(), value);
                    }
                    records.add(record);
                }
            }
            return records;
        }
    }

    /**
     * JSON Data Provider Implementation
     */
    public static class JsonDataProvider implements DataProvider {
        private final ObjectMapper mapper = new ObjectMapper();

        @Override
        public Object loadData(Path filePath) throws Exception {
            return mapper.readValue(filePath.toFile(), Object.class);
        }
    }

    /**
     * Database Data Provider Stub
     */
    public static class DatabaseDataProvider implements DataProvider {
        @Override
        public Object loadData(Path filePath) throws Exception {
            // Read SQL queries from file and execute them
            List<String> queries = Files.readAllLines(filePath);
            // This would actually connect to a database in a real implementation
            logger.warn("DatabaseDataProvider is a stub - would execute queries: {}", queries);
            return Collections.emptyList();
        }
    }

    /**
     * External API Data Provider Stub
     */
    public static class ExternalApiDataProvider implements DataProvider {
        @Override
        public Object loadData(Path filePath) throws Exception {
            // Read API endpoint configuration from file
            Properties config = new Properties();
            try (InputStream input = Files.newInputStream(filePath)) {
                config.load(input);
            }
            // This would actually call external APIs in a real implementation
            logger.warn("ExternalApiDataProvider is a stub - would call API with config: {}", config);
            return Collections.emptyMap();
        }
    }

    /**
     * Data Lifecycle Tracking
     */
    public static class DataLifecycle {
        public enum Scope { GLOBAL, THREAD }

        public final String key;
        public final Scope scope;
        public final long createdTimestamp;
        public long lastAccessedTimestamp;

        public DataLifecycle(String key, Scope scope, long createdTimestamp) {
            this.key = key;
            this.scope = scope;
            this.createdTimestamp = createdTimestamp;
            this.lastAccessedTimestamp = createdTimestamp;
        }

        public long getAgeMillis() {
            return System.currentTimeMillis() - createdTimestamp;
        }

        public long getTimeSinceLastAccess() {
            return System.currentTimeMillis() - lastAccessedTimestamp;
        }

        public void updateLastAccess() {
            this.lastAccessedTimestamp = System.currentTimeMillis();
        }
    }

    /**
     * Test Data Generator for common patterns
     */
    public static class TestDataGenerator {
        private static final ThreadLocalRandom random = ThreadLocalRandom.current();

        public static String randomString(int length) {
            String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
            StringBuilder sb = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                sb.append(chars.charAt(random.nextInt(chars.length())));
            }
            return sb.toString();
        }

        public static int randomInt(int min, int max) {
            return random.nextInt(min, max + 1);
        }

        public static String randomPhoneNumber() {
            return String.format("(%03d) %03d-%04d",
                    random.nextInt(100, 999),
                    random.nextInt(100, 999),
                    random.nextInt(1000, 9999));
        }

        public static Date randomDate() {
            return new Date(System.currentTimeMillis() - random.nextLong(365L * 24 * 60 * 60 * 1000));
        }
    }
}