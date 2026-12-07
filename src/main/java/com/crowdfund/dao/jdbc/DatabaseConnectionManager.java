package com.crowdfund.dao.jdbc;

import com.crowdfund.exception.DatabaseOperationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Manages raw JDBC database connectivity and transactions.
 * Supports Spring-managed DataSource pooling as well as externalized
 * properties configuration via {@code db.properties}.
 */
@Component
public class DatabaseConnectionManager {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConnectionManager.class);
    private static final String DEFAULT_PROPERTIES_RESOURCE = "db.properties";

    private final DataSource dataSource;
    private final String jdbcUrl;
    private final String jdbcUsername;
    private final String jdbcPassword;

    @Autowired
    public DatabaseConnectionManager(DataSource dataSource) {
        this.dataSource = (dataSource != null && !(dataSource instanceof TransactionAwareDataSourceProxy))
                ? new TransactionAwareDataSourceProxy(dataSource)
                : dataSource;
        this.jdbcUrl = null;
        this.jdbcUsername = null;
        this.jdbcPassword = null;
    }

    /**
     * Creates a standalone connection manager configured from externalized properties.
     */
    public DatabaseConnectionManager(Properties dbProperties) {
        this.dataSource = null;
        this.jdbcUrl = resolvePlaceholder(dbProperties.getProperty("db.url", ""));
        this.jdbcUsername = resolvePlaceholder(dbProperties.getProperty("db.username", ""));
        this.jdbcPassword = resolvePlaceholder(dbProperties.getProperty("db.password", ""));
        String driver = resolvePlaceholder(dbProperties.getProperty("db.driver", ""));
        if (!driver.isBlank()) {
            try {
                Class.forName(driver);
            } catch (ClassNotFoundException e) {
                throw new DatabaseOperationException("Failed to load JDBC driver: " + driver, e);
            }
        }
    }

    /**
     * Loads JDBC configuration from a classpath properties file (e.g., {@code db.properties}).
     */
    public static DatabaseConnectionManager fromProperties(String resourceName) {
        String target = (resourceName == null || resourceName.isBlank()) ? DEFAULT_PROPERTIES_RESOURCE : resourceName;
        Properties props = new Properties();
        try (InputStream in = DatabaseConnectionManager.class.getClassLoader().getResourceAsStream(target)) {
            if (in == null) {
                throw new DatabaseOperationException("Database properties file not found on classpath: " + target, null);
            }
            props.load(in);
            return new DatabaseConnectionManager(props);
        } catch (IOException e) {
            throw new DatabaseOperationException("Failed to load database properties from " + target, e);
        }
    }

    private static String resolvePlaceholder(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("${") && trimmed.endsWith("}")) {
            String inner = trimmed.substring(2, trimmed.length() - 1);
            int colonIdx = inner.indexOf(':');
            String envKey = colonIdx >= 0 ? inner.substring(0, colonIdx) : inner;
            String fallback = colonIdx >= 0 ? inner.substring(colonIdx + 1) : "";
            String envVal = System.getenv(envKey);
            if (envVal != null) {
                return envVal;
            }
            return resolvePlaceholder(fallback);
        }
        return trimmed;
    }

    /**
     * Obtains a standard JDBC Connection from the configured DataSource or properties.
     */
    public Connection getConnection() throws SQLException {
        if (dataSource != null) {
            return dataSource.getConnection();
        }
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new SQLException("JDBC URL is not configured in " + DEFAULT_PROPERTIES_RESOURCE);
        }
        return DriverManager.getConnection(jdbcUrl, jdbcUsername, jdbcPassword);
    }

    /**
     * Tests connectivity using try-with-resources and standard JDBC APIs.
     */
    public boolean testConnectivity() {
        try (Connection conn = getConnection()) {
            boolean valid = conn.isValid(2);
            log.info("JDBC Connectivity Verification: Success! Database product: {}",
                    conn.getMetaData().getDatabaseProductName());
            return valid;
        } catch (SQLException e) {
            log.error("JDBC Connectivity Verification Failed: {}", e.getMessage());
            return false;
        }
    }

    @FunctionalInterface
    public interface TransactionCallback<T> {
        T doInTransaction(Connection connection) throws SQLException;
    }

    /**
     * Executes database operations within an explicit JDBC transaction using try-with-resources
     * to guarantee connection closure and prevent leaks.
     */
    public <T> T executeInTransaction(TransactionCallback<T> action) {
        try (Connection conn = getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                T result = action.doInTransaction(conn);
                conn.commit();
                return result;
            } catch (Exception e) {
                try {
                    conn.rollback();
                    log.warn("JDBC Transaction rolled back due to error: {}", e.getMessage());
                } catch (SQLException ex) {
                    log.error("Failed to rollback JDBC transaction", ex);
                }
                throw new DatabaseOperationException("JDBC Transaction failed: " + e.getMessage(), e);
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to acquire or close JDBC connection: " + e.getMessage(), e);
        }
    }
}
