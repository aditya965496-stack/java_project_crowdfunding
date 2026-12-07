package com.crowdfund.dao.jdbc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Dedicated JDBC DAO for schema maintenance operations.
 * Keeps raw SQL and resource management encapsulated in the DAO layer.
 */
@Repository
public class SchemaMaintenanceJdbcDao {

    private static final Logger log = LoggerFactory.getLogger(SchemaMaintenanceJdbcDao.class);
    private static final Pattern SAFE_SQL_IDENTIFIER = Pattern.compile("^[A-Za-z0-9_]+$");

    private final DatabaseConnectionManager connectionManager;

    public SchemaMaintenanceJdbcDao(DatabaseConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    /**
     * Patches legacy H2 check constraints on the contributions status column so new enum values are accepted.
     * Uses try-with-resources for all JDBC resources and parameterized queries where supported.
     */
    public void patchContributionStatusConstraints() {
        String findConstraintsSql =
                "SELECT CONSTRAINT_NAME FROM INFORMATION_SCHEMA.CONSTRAINTS " +
                "WHERE UPPER(TABLE_NAME) = ? AND CONSTRAINT_TYPE = ?";

        try (Connection conn = connectionManager.getConnection()) {
            List<String> constraintsToDrop = new ArrayList<>();

            try (PreparedStatement ps = conn.prepareStatement(findConstraintsSql)) {
                ps.setString(1, "CONTRIBUTIONS");
                ps.setString(2, "CHECK");
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String constraintName = rs.getString("CONSTRAINT_NAME");
                        if (constraintName != null && SAFE_SQL_IDENTIFIER.matcher(constraintName).matches()) {
                            constraintsToDrop.add(constraintName);
                        }
                    }
                }
            } catch (SQLException ignored) {
                // Non-H2 databases (e.g., MySQL) do not use INFORMATION_SCHEMA.CONSTRAINTS
            }

            for (String constraintName : constraintsToDrop) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE contributions DROP CONSTRAINT " + constraintName);
                    log.info("Dropped legacy constraint: {}", constraintName);
                } catch (SQLException ignored) {
                }
            }

            try (Statement stmt = conn.createStatement()) {
                stmt.execute("ALTER TABLE contributions ALTER COLUMN status VARCHAR(50)");
            } catch (SQLException ignored) {
            }
        } catch (SQLException e) {
            log.warn("Database schema patch note: {}", e.getMessage());
        }
    }
}
