package com.crowdfund.dao.jdbc;

import com.crowdfund.dao.GenericDao;
import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.ContributionStatus;
import com.crowdfund.entity.User;
import com.crowdfund.exception.DatabaseOperationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Dedicated DAO class for database operations using JDBC (Connection, PreparedStatement, ResultSet).
 * <p>
 * Best Practice Adherence:
 * <ul>
 *   <li><b>Try-with-resources:</b> All database connections, statements, and result sets are managed
 *       within try-with-resources blocks to prevent resource and connection leaks.</li>
 *   <li><b>PreparedStatement Parameters:</b> All queries use parameterized placeholders ('?') instead of
 *       string concatenation to prevent SQL injection vulnerabilities.</li>
 *   <li><b>Dedicated DAO Layer:</b> Encapsulates persistence logic away from controllers and UI views,
 *       ensuring clean MVC architectural separation.</li>
 * </ul>
 */
@Repository
public class ContributionJdbcDao implements GenericDao<Contribution, Long> {

    private static final Logger log = LoggerFactory.getLogger(ContributionJdbcDao.class);
    private final DatabaseConnectionManager connectionManager;

    public ContributionJdbcDao(DatabaseConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    /**
     * Updates payment verification status using raw JDBC PreparedStatement.
     */
    public boolean updatePaymentVerification(Long contributionId, ContributionStatus status,
                                             String adminNotes, Long adminUserId, LocalDateTime verifiedAt) {
        String sql = "UPDATE contributions SET status = ?, admin_notes = ?, verified_by_user_id = ?, verified_at = ? " +
                     "WHERE id = ?";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, status.name());
            ps.setString(2, adminNotes);
            if (adminUserId != null) {
                ps.setLong(3, adminUserId);
            } else {
                ps.setNull(3, Types.BIGINT);
            }
            ps.setTimestamp(4, verifiedAt != null ? Timestamp.valueOf(verifiedAt) : Timestamp.valueOf(LocalDateTime.now()));
            ps.setLong(5, contributionId);

            int rows = ps.executeUpdate();
            log.info("[JDBC] Updated contribution status: id={}, status={}, rowsAffected={}", contributionId, status, rows);
            return rows > 0;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to update contribution status via JDBC", e);
        }
    }

    /**
     * Calculates total verified contribution amount for a campaign via JDBC.
     */
    public BigDecimal calculateVerifiedTotalForCampaign(Long campaignId) {
        String sql = "SELECT COALESCE(SUM(amount), 0) AS total_raised FROM contributions " +
                     "WHERE campaign_id = ? AND status = 'SUCCESS'";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, campaignId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getBigDecimal("total_raised");
                }
            }
            return BigDecimal.ZERO;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to calculate total verified amount via JDBC", e);
        }
    }

    /**
     * Finds pending contributions using JDBC PreparedStatement and ResultSet.
     */
    public List<Long> findPendingVerificationContributionIds() {
        String sql = "SELECT id FROM contributions WHERE status = 'PENDING_VERIFICATION' ORDER BY contributed_at DESC";
        List<Long> ids = new ArrayList<>();

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                ids.add(rs.getLong("id"));
            }
            return ids;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to retrieve pending contribution IDs via JDBC", e);
        }
    }

    @Override
    public Contribution save(Contribution entity) {
        if (entity.getId() == null) {
            if (entity.getCampaign() == null || entity.getCampaign().getId() == null) {
                throw new DatabaseOperationException("Campaign ID is required when saving a contribution via JDBC");
            }
            if (entity.getContributor() == null || entity.getContributor().getId() == null) {
                throw new DatabaseOperationException("Contributor ID is required when saving a contribution via JDBC");
            }

            String sql = "INSERT INTO contributions (campaign_id, contributor_id, amount, payment_method, upi_id, " +
                         "utr_number, payment_screenshot_path, admin_notes, status, contributed_at, " +
                         "transaction_id, idempotency_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

            try (Connection conn = connectionManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

                ps.setLong(1, entity.getCampaign().getId());
                ps.setLong(2, entity.getContributor().getId());
                ps.setBigDecimal(3, entity.getAmount());
                ps.setString(4, entity.getPaymentMethod());
                ps.setString(5, entity.getUpiId());
                ps.setString(6, entity.getUtrNumber());
                ps.setString(7, entity.getPaymentScreenshotPath());
                ps.setString(8, entity.getAdminNotes());
                ps.setString(9, entity.getStatus() != null ? entity.getStatus().name() : ContributionStatus.PENDING_VERIFICATION.name());
                ps.setTimestamp(10, entity.getContributedAt() != null
                        ? Timestamp.valueOf(entity.getContributedAt())
                        : Timestamp.valueOf(LocalDateTime.now()));
                ps.setString(11, entity.getTransactionId());
                ps.setString(12, entity.getIdempotencyKey());

                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        entity.setId(keys.getLong(1));
                    }
                }
                return entity;
            } catch (SQLException e) {
                throw new DatabaseOperationException("Failed to insert contribution via JDBC", e);
            }
        } else {
            String sql = "UPDATE contributions SET status = ?, admin_notes = ?, verified_by_user_id = ?, verified_at = ? WHERE id = ?";
            try (Connection conn = connectionManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {

                ps.setString(1, entity.getStatus().name());
                ps.setString(2, entity.getAdminNotes());
                if (entity.getVerifiedBy() != null && entity.getVerifiedBy().getId() != null) {
                    ps.setLong(3, entity.getVerifiedBy().getId());
                } else {
                    ps.setNull(3, Types.BIGINT);
                }
                ps.setTimestamp(4, entity.getVerifiedAt() != null ? Timestamp.valueOf(entity.getVerifiedAt()) : null);
                ps.setLong(5, entity.getId());

                ps.executeUpdate();
                return entity;
            } catch (SQLException e) {
                throw new DatabaseOperationException("Failed to update contribution via JDBC", e);
            }
        }
    }

    private static final String BASE_SELECT_SQL =
            "SELECT c.id, c.amount, c.payment_method, c.upi_id, c.utr_number, " +
            "c.payment_screenshot_path, c.admin_notes, c.status, c.contributed_at, " +
            "c.verified_at, c.transaction_id, c.idempotency_key, " +
            "camp.id AS campaign_id, camp.title AS campaign_title, " +
            "creator.id AS campaign_creator_id, creator.email AS campaign_creator_email, " +
            "u.id AS contributor_id, u.name AS contributor_name, u.email AS contributor_email " +
            "FROM contributions c " +
            "LEFT JOIN campaigns camp ON c.campaign_id = camp.id " +
            "LEFT JOIN users creator ON camp.creator_id = creator.id " +
            "LEFT JOIN users u ON c.contributor_id = u.id ";

    @Override
    public Optional<Contribution> findById(Long id) {
        String sql = BASE_SELECT_SQL + "WHERE c.id = ?";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToContribution(rs));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to find contribution by ID via JDBC", e);
        }
    }

    public Optional<Contribution> findByUtrNumber(String utrNumber) {
        String sql = BASE_SELECT_SQL + "WHERE c.utr_number = ?";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, utrNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToContribution(rs));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to find contribution by UTR via JDBC", e);
        }
    }

    @Override
    public List<Contribution> findAll() {
        String sql = BASE_SELECT_SQL + "ORDER BY c.contributed_at DESC";
        List<Contribution> list = new ArrayList<>();

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(mapRowToContribution(rs));
            }
            return list;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to retrieve contributions via JDBC", e);
        }
    }

    @Override
    public void deleteById(Long id) {
        String sql = "DELETE FROM contributions WHERE id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to delete contribution via JDBC", e);
        }
    }

    @Override
    public long count() {
        String sql = "SELECT COUNT(*) AS total FROM contributions";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getLong("total");
            }
            return 0;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to count contributions via JDBC", e);
        }
    }

    private Contribution mapRowToContribution(ResultSet rs) throws SQLException {
        Contribution c = new Contribution();
        c.setId(rs.getLong("id"));
        c.setAmount(rs.getBigDecimal("amount"));
        c.setPaymentMethod(rs.getString("payment_method"));
        c.setUpiId(rs.getString("upi_id"));
        c.setUtrNumber(rs.getString("utr_number"));
        c.setPaymentScreenshotPath(rs.getString("payment_screenshot_path"));
        c.setAdminNotes(rs.getString("admin_notes"));
        c.setTransactionId(rs.getString("transaction_id"));
        c.setIdempotencyKey(rs.getString("idempotency_key"));

        String statusStr = rs.getString("status");
        if (statusStr != null) {
            try {
                c.setStatus(ContributionStatus.valueOf(statusStr));
            } catch (IllegalArgumentException e) {
                c.setStatus(ContributionStatus.PENDING_VERIFICATION);
            }
        }

        Timestamp contributedAt = rs.getTimestamp("contributed_at");
        if (contributedAt != null) {
            c.setContributedAt(contributedAt.toLocalDateTime());
        }

        Timestamp verifiedAt = rs.getTimestamp("verified_at");
        if (verifiedAt != null) {
            c.setVerifiedAt(verifiedAt.toLocalDateTime());
        }

        long campaignId = rs.getLong("campaign_id");
        if (!rs.wasNull() && campaignId > 0) {
            Campaign campaign = new Campaign();
            campaign.setId(campaignId);
            campaign.setTitle(rs.getString("campaign_title"));
            long creatorId = rs.getLong("campaign_creator_id");
            if (!rs.wasNull() && creatorId > 0) {
                User creator = new User();
                creator.setId(creatorId);
                creator.setEmail(rs.getString("campaign_creator_email"));
                campaign.setCreator(creator);
            }
            c.setCampaign(campaign);
        }

        long contributorId = rs.getLong("contributor_id");
        if (!rs.wasNull() && contributorId > 0) {
            User contributor = new User();
            contributor.setId(contributorId);
            contributor.setName(rs.getString("contributor_name"));
            contributor.setEmail(rs.getString("contributor_email"));
            c.setContributor(contributor);
        }

        return c;
    }
}
