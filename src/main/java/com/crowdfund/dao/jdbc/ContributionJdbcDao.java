package com.crowdfund.dao.jdbc;

import com.crowdfund.dao.GenericDao;
import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.ContributionStatus;
import com.crowdfund.exception.DatabaseOperationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Dedicated DAO class for contribution database operations using JDBC
 * (Connection, PreparedStatement, ResultSet) with try-with-resources.
 */
@Repository
public class ContributionJdbcDao implements GenericDao<Contribution, Long> {

    private static final Logger log = LoggerFactory.getLogger(ContributionJdbcDao.class);
    private final DatabaseConnectionManager connectionManager;

    public ContributionJdbcDao(DatabaseConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    /**
     * Updates payment verification status using a parameterized JDBC PreparedStatement.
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
     * Calculates total verified contribution amount for a campaign via parameterized JDBC.
     */
    public BigDecimal calculateVerifiedTotalForCampaign(Long campaignId) {
        String sql = "SELECT COALESCE(SUM(amount), 0) AS total_raised FROM contributions " +
                     "WHERE campaign_id = ? AND status = ?";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, campaignId);
            ps.setString(2, ContributionStatus.SUCCESS.name());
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
     * Finds pending contributions using a parameterized JDBC PreparedStatement and ResultSet.
     */
    public List<Long> findPendingVerificationContributionIds() {
        String sql = "SELECT id FROM contributions WHERE status = ? ORDER BY contributed_at DESC";
        List<Long> ids = new ArrayList<>();

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, ContributionStatus.PENDING_VERIFICATION.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong("id"));
                }
            }
            return ids;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to retrieve pending contribution IDs via JDBC", e);
        }
    }

    /**
     * Finds a contribution record by its UTR reference number using PreparedStatement.
     */
    public Optional<Contribution> findByUtrNumber(String utrNumber) {
        if (utrNumber == null || utrNumber.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT id, amount, payment_method, upi_id, utr_number, payment_screenshot_path, " +
                     "admin_notes, verified_at, idempotency_key, transaction_id, status, contributed_at " +
                     "FROM contributions WHERE utr_number = ?";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, utrNumber.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to find contribution by UTR via JDBC", e);
        }
    }

    @Override
    public Contribution save(Contribution entity) {
        // Managed by service layer in conjunction with JPA
        return entity;
    }

    @Override
    public Optional<Contribution> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        String sql = "SELECT id, amount, payment_method, upi_id, utr_number, payment_screenshot_path, " +
                     "admin_notes, verified_at, idempotency_key, transaction_id, status, contributed_at " +
                     "FROM contributions WHERE id = ?";

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to find contribution by ID via JDBC", e);
        }
    }

    @Override
    public List<Contribution> findAll() {
        String sql = "SELECT id, amount, payment_method, upi_id, utr_number, payment_screenshot_path, " +
                     "admin_notes, verified_at, idempotency_key, transaction_id, status, contributed_at " +
                     "FROM contributions ORDER BY contributed_at DESC";
        List<Contribution> results = new ArrayList<>();

        try (Connection conn = connectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
            return results;
        } catch (SQLException e) {
            throw new DatabaseOperationException("Failed to list contributions via JDBC", e);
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

    private Contribution mapRow(ResultSet rs) throws SQLException {
        Contribution c = new Contribution();
        c.setId(rs.getLong("id"));
        c.setAmount(rs.getBigDecimal("amount"));
        c.setPaymentMethod(rs.getString("payment_method"));
        c.setUpiId(rs.getString("upi_id"));
        c.setUtrNumber(rs.getString("utr_number"));
        c.setPaymentScreenshotPath(rs.getString("payment_screenshot_path"));
        c.setAdminNotes(rs.getString("admin_notes"));
        Timestamp verifiedAt = rs.getTimestamp("verified_at");
        if (verifiedAt != null) {
            c.setVerifiedAt(verifiedAt.toLocalDateTime());
        }
        c.setIdempotencyKey(rs.getString("idempotency_key"));
        c.setTransactionId(rs.getString("transaction_id"));
        String statusStr = rs.getString("status");
        if (statusStr != null) {
            c.setStatus(ContributionStatus.valueOf(statusStr));
        }
        Timestamp contributedAt = rs.getTimestamp("contributed_at");
        if (contributedAt != null) {
            c.setContributedAt(contributedAt.toLocalDateTime());
        }
        return c;
    }
}
