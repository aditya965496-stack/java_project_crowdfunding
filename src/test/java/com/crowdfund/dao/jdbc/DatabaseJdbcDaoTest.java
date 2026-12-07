package com.crowdfund.dao.jdbc;

import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.ContributionStatus;
import com.crowdfund.exception.DatabaseOperationException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseJdbcDaoTest {

    private DatabaseConnectionManager connectionManager;
    private ContributionJdbcDao contributionJdbcDao;
    private SchemaMaintenanceJdbcDao schemaMaintenanceJdbcDao;

    @BeforeEach
    void setUp() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:test_jdbc_dao_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        ds.setUser("sa");
        ds.setPassword("");

        connectionManager = new DatabaseConnectionManager(ds);
        contributionJdbcDao = new ContributionJdbcDao(connectionManager);
        schemaMaintenanceJdbcDao = new SchemaMaintenanceJdbcDao(connectionManager);

        try (Connection conn = connectionManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    CREATE TABLE contributions (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        campaign_id BIGINT NOT NULL,
                        contributor_id BIGINT NOT NULL,
                        amount DECIMAL(15,2) NOT NULL,
                        payment_method VARCHAR(50),
                        upi_id VARCHAR(100),
                        utr_number VARCHAR(100),
                        payment_screenshot_path VARCHAR(255),
                        admin_notes VARCHAR(255),
                        verified_by_user_id BIGINT,
                        verified_at TIMESTAMP,
                        idempotency_key VARCHAR(100),
                        transaction_id VARCHAR(100),
                        status VARCHAR(30) NOT NULL,
                        contributed_at TIMESTAMP NOT NULL
                    )
                    """);
            stmt.execute("""
                    INSERT INTO contributions
                    (campaign_id, contributor_id, amount, payment_method, upi_id, utr_number, idempotency_key, transaction_id, status, contributed_at)
                    VALUES
                    (1, 10, 500.00, 'UPI', 'test@oksbi', 'UTR123456789', 'IDEM-1', 'TXN-1', 'PENDING_VERIFICATION', CURRENT_TIMESTAMP),
                    (1, 11, 1500.00, 'UPI', 'test@oksbi', 'UTR987654321', 'IDEM-2', 'TXN-2', 'SUCCESS', CURRENT_TIMESTAMP)
                    """);
        }
    }

    @Test
    @DisplayName("should load JDBC configuration from externalized db.properties")
    void shouldLoadExternalizedDbProperties() {
        Properties props = new Properties();
        props.setProperty("db.url", "jdbc:h2:mem:props_test_" + System.nanoTime());
        props.setProperty("db.driver", "org.h2.Driver");
        props.setProperty("db.username", "sa");
        props.setProperty("db.password", "");

        DatabaseConnectionManager mgr = new DatabaseConnectionManager(props);
        assertTrue(mgr.testConnectivity());

        DatabaseConnectionManager classpathMgr = DatabaseConnectionManager.fromProperties("db.properties");
        assertNotNull(classpathMgr);
    }

    @Test
    @DisplayName("should execute transaction with try-with-resources and rollback on failure")
    void shouldCommitAndRollbackTransactionsCleanly() {
        String result = connectionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM contributions");
                 var rs = ps.executeQuery()) {
                rs.next();
                return "count=" + rs.getInt(1);
            }
        });
        assertEquals("count=2", result);

        assertThrows(DatabaseOperationException.class, () ->
                connectionManager.executeInTransaction(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "DELETE FROM contributions WHERE id = ?")) {
                        ps.setLong(1, 1L);
                        ps.executeUpdate();
                    }
                    throw new IllegalStateException("Simulated error to force rollback");
                }));

        // Verify rollback preserved both rows
        assertEquals(2L, contributionJdbcDao.count());
    }

    @Test
    @DisplayName("should safely query and update via PreparedStatement without SQL injection")
    void shouldUseParameterizedPreparedStatements() {
        // SQL injection attempt should not return any rows
        Optional<Contribution> injected = contributionJdbcDao.findByUtrNumber("' OR '1'='1");
        assertTrue(injected.isEmpty());

        Optional<Contribution> valid = contributionJdbcDao.findByUtrNumber("UTR123456789");
        assertTrue(valid.isPresent());
        assertEquals(new BigDecimal("500.00"), valid.get().getAmount());

        List<Long> pendingIds = contributionJdbcDao.findPendingVerificationContributionIds();
        assertEquals(1, pendingIds.size());

        boolean updated = contributionJdbcDao.updatePaymentVerification(
                pendingIds.get(0),
                ContributionStatus.SUCCESS,
                "Verified safely",
                99L,
                LocalDateTime.now()
        );
        assertTrue(updated);
        assertEquals(new BigDecimal("2000.00"), contributionJdbcDao.calculateVerifiedTotalForCampaign(1L));
        assertEquals(2, contributionJdbcDao.findAll().size());
        assertTrue(contributionJdbcDao.findById(1L).isPresent());
    }

    @Test
    @DisplayName("should patch H2 check constraints cleanly via SchemaMaintenanceJdbcDao")
    void shouldPatchSchemaConstraintsSafely() {
        assertDoesNotThrow(() -> schemaMaintenanceJdbcDao.patchContributionStatusConstraints());
    }
}
