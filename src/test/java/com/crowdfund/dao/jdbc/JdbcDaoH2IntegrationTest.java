package com.crowdfund.dao.jdbc;

import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.ContributionStatus;
import com.crowdfund.entity.User;
import com.crowdfund.exception.DatabaseOperationException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class JdbcDaoH2IntegrationTest {

    private static JdbcDataSource dataSource;
    private DatabaseConnectionManager connectionManager;
    private ContributionJdbcDao dao;

    @BeforeAll
    static void initSchema() throws SQLException {
        dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:jdbc_dao_it;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");

        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE users (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100), email VARCHAR(150))");
            stmt.execute("CREATE TABLE campaigns (id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(200), creator_id BIGINT)");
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
            stmt.execute("INSERT INTO users (id, name, email) VALUES (1, 'Creator User', 'creator@test.com')");
            stmt.execute("INSERT INTO users (id, name, email) VALUES (2, 'Backer User', 'backer@test.com')");
            stmt.execute("INSERT INTO users (id, name, email) VALUES (3, 'Admin User', 'admin@test.com')");
            stmt.execute("INSERT INTO campaigns (id, title, creator_id) VALUES (10, 'Clean Water Project', 1)");
        }
    }

    @BeforeEach
    void setUp() throws SQLException {
        connectionManager = new DatabaseConnectionManager(dataSource);
        dao = new ContributionJdbcDao(connectionManager);
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM contributions")) {
            ps.executeUpdate();
        }
    }

    @Test
    @DisplayName("testConnectivity() should verify real H2 connection")
    void shouldVerifyRealConnectivity() {
        assertTrue(connectionManager.testConnectivity());
    }

    @Test
    @DisplayName("save(), findById(), and findByUtrNumber() should hydrate joined campaign, creator, and contributor")
    void shouldSaveAndHydrateJoinedEntities() {
        Contribution c = buildContribution("UTR-REAL-1001", new BigDecimal("750.00"), ContributionStatus.PENDING_VERIFICATION);
        Contribution saved = dao.save(c);
        assertNotNull(saved.getId());

        Optional<Contribution> byId = dao.findById(saved.getId());
        assertTrue(byId.isPresent());
        Contribution hydrated = byId.get();
        assertEquals(new BigDecimal("750.00"), hydrated.getAmount());
        assertNotNull(hydrated.getCampaign());
        assertEquals("Clean Water Project", hydrated.getCampaign().getTitle());
        assertNotNull(hydrated.getCampaign().getCreator());
        assertEquals("creator@test.com", hydrated.getCampaign().getCreator().getEmail());
        assertNotNull(hydrated.getContributor());
        assertEquals("Backer User", hydrated.getContributor().getName());
        assertEquals("backer@test.com", hydrated.getContributor().getEmail());

        Optional<Contribution> byUtr = dao.findByUtrNumber("UTR-REAL-1001");
        assertTrue(byUtr.isPresent());
        assertEquals(saved.getId(), byUtr.get().getId());
    }

    @Test
    @DisplayName("findByUtrNumber() should resist SQL injection payloads via PreparedStatement")
    void shouldPreventSqlInjectionInQueries() {
        dao.save(buildContribution("UTR-SAFE-1", new BigDecimal("100.00"), ContributionStatus.SUCCESS));

        Optional<Contribution> injected = dao.findByUtrNumber("' OR '1'='1");
        assertTrue(injected.isEmpty());
    }

    @Test
    @DisplayName("updatePaymentVerification(), calculateVerifiedTotalForCampaign(), and pending IDs should work on H2")
    void shouldUpdateVerificationAndAggregateTotals() {
        Contribution pending = dao.save(buildContribution("UTR-P-1", new BigDecimal("250.00"), ContributionStatus.PENDING_VERIFICATION));
        dao.save(buildContribution("UTR-S-1", new BigDecimal("500.00"), ContributionStatus.SUCCESS));

        List<Long> pendingIds = dao.findPendingVerificationContributionIds();
        assertEquals(List.of(pending.getId()), pendingIds);
        assertEquals(0, new BigDecimal("500.00").compareTo(dao.calculateVerifiedTotalForCampaign(10L)));

        boolean updated = dao.updatePaymentVerification(
                pending.getId(), ContributionStatus.SUCCESS, "Approved via H2 test", 3L, LocalDateTime.now());
        assertTrue(updated);
        assertTrue(dao.findPendingVerificationContributionIds().isEmpty());
        assertEquals(0, new BigDecimal("750.00").compareTo(dao.calculateVerifiedTotalForCampaign(10L)));
        assertEquals(2L, dao.count());

        dao.deleteById(pending.getId());
        assertEquals(1L, dao.count());
    }

    @Test
    @DisplayName("save() should reject contributions missing campaign or contributor IDs")
    void shouldRejectMissingForeignKeys() {
        Contribution missingCampaign = new Contribution();
        missingCampaign.setAmount(new BigDecimal("10.00"));
        assertThrows(DatabaseOperationException.class, () -> dao.save(missingCampaign));
    }

    @Test
    @DisplayName("executeInTransaction() should rollback changes when an error occurs")
    void shouldRollbackTransactionOnError() {
        assertThrows(DatabaseOperationException.class, () ->
                connectionManager.executeInTransaction(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO contributions (campaign_id, contributor_id, amount, status, contributed_at) VALUES (?, ?, ?, ?, ?)")) {
                        ps.setLong(1, 10L);
                        ps.setLong(2, 2L);
                        ps.setBigDecimal(3, new BigDecimal("999.00"));
                        ps.setString(4, "SUCCESS");
                        ps.setTimestamp(5, java.sql.Timestamp.valueOf(LocalDateTime.now()));
                        ps.executeUpdate();
                    }
                    throw new IllegalStateException("Force rollback");
                })
        );

        assertEquals(0L, dao.count());
    }

    private Contribution buildContribution(String utr, BigDecimal amount, ContributionStatus status) {
        Campaign campaign = new Campaign();
        campaign.setId(10L);
        User contributor = new User();
        contributor.setId(2L);

        Contribution c = new Contribution();
        c.setCampaign(campaign);
        c.setContributor(contributor);
        c.setAmount(amount);
        c.setPaymentMethod("UPI");
        c.setUpiId("merchant@oksbi");
        c.setUtrNumber(utr);
        c.setTransactionId("TXN-" + utr);
        c.setIdempotencyKey("IDEM-" + utr);
        c.setStatus(status);
        c.setContributedAt(LocalDateTime.now());
        return c;
    }
}
