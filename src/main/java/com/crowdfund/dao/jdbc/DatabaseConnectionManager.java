package com.crowdfund.dao.jdbc;

import com.crowdfund.exception.DatabaseOperationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Manages raw JDBC database connectivity and explicit transactions.
 */
@Component
public class DatabaseConnectionManager {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConnectionManager.class);

    private final DataSource dataSource;

    public DatabaseConnectionManager(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Obtains a standard JDBC Connection from the pool.
     */
    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    /**
     * Tests connectivity using standard JDBC APIs with try-with-resources.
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
     * Executes database operations within an explicit JDBC transaction.
     * Uses try-with-resources to guarantee connection closure and prevent leaks.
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
                throw e;
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (Exception e) {
            throw new DatabaseOperationException("JDBC Transaction failed: " + e.getMessage(), e);
        }
    }
}
