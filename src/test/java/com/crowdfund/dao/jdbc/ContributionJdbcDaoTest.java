package com.crowdfund.dao.jdbc;

import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.ContributionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ContributionJdbcDaoTest {

    @Mock
    private DatabaseConnectionManager connectionManager;

    @Mock
    private Connection connection;

    @Mock
    private PreparedStatement preparedStatement;

    @Mock
    private ResultSet resultSet;

    private ContributionJdbcDao dao;

    @BeforeEach
    void setUp() throws SQLException {
        dao = new ContributionJdbcDao(connectionManager);
        lenient().when(connectionManager.getConnection()).thenReturn(connection);
    }

    @Test
    @DisplayName("updatePaymentVerification() should use PreparedStatement parameters and return true on success")
    void testUpdatePaymentVerification() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeUpdate()).thenReturn(1);

        boolean updated = dao.updatePaymentVerification(
                10L, ContributionStatus.SUCCESS, "Verified receipt", 1L, LocalDateTime.now());

        assertTrue(updated);
        verify(preparedStatement).setString(1, "SUCCESS");
        verify(preparedStatement).setString(2, "Verified receipt");
        verify(preparedStatement).setLong(3, 1L);
        verify(preparedStatement, times(1)).setTimestamp(eq(4), any(Timestamp.class));
        verify(preparedStatement).setLong(5, 10L);
        verify(preparedStatement).close();
        verify(connection).close();
    }

    @Test
    @DisplayName("calculateVerifiedTotalForCampaign() should query with PreparedStatement parameter")
    void testCalculateVerifiedTotalForCampaign() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getBigDecimal("total_raised")).thenReturn(new BigDecimal("5000.00"));

        BigDecimal total = dao.calculateVerifiedTotalForCampaign(100L);

        assertEquals(new BigDecimal("5000.00"), total);
        verify(preparedStatement).setLong(1, 100L);
        verify(resultSet).close();
        verify(preparedStatement).close();
        verify(connection).close();
    }

    @Test
    @DisplayName("findPendingVerificationContributionIds() should retrieve IDs using PreparedStatement")
    void testFindPendingVerificationContributionIds() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getLong("id")).thenReturn(101L, 102L);

        List<Long> ids = dao.findPendingVerificationContributionIds();

        assertEquals(2, ids.size());
        assertEquals(101L, ids.get(0));
        assertEquals(102L, ids.get(1));
        verify(resultSet).close();
        verify(preparedStatement).close();
        verify(connection).close();
    }

    @Test
    @DisplayName("findById() should use PreparedStatement parameter and map result properly")
    void testFindById() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getLong("id")).thenReturn(55L);
        when(resultSet.getBigDecimal("amount")).thenReturn(new BigDecimal("250.00"));
        when(resultSet.getString("payment_method")).thenReturn("UPI");
        when(resultSet.getString("utr_number")).thenReturn("UTR123456");
        when(resultSet.getString("status")).thenReturn("SUCCESS");

        Optional<Contribution> result = dao.findById(55L);

        assertTrue(result.isPresent());
        assertEquals(55L, result.get().getId());
        assertEquals(new BigDecimal("250.00"), result.get().getAmount());
        assertEquals("UTR123456", result.get().getUtrNumber());
        assertEquals(ContributionStatus.SUCCESS, result.get().getStatus());
        verify(preparedStatement).setLong(1, 55L);
        verify(resultSet).close();
        verify(preparedStatement).close();
        verify(connection).close();
    }

    @Test
    @DisplayName("findByUtrNumber() should query with PreparedStatement parameter")
    void testFindByUtrNumber() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getLong("id")).thenReturn(77L);
        when(resultSet.getString("utr_number")).thenReturn("UTR999999");
        when(resultSet.getString("status")).thenReturn("PENDING_VERIFICATION");

        Optional<Contribution> result = dao.findByUtrNumber("UTR999999");

        assertTrue(result.isPresent());
        assertEquals(77L, result.get().getId());
        assertEquals("UTR999999", result.get().getUtrNumber());
        verify(preparedStatement).setString(1, "UTR999999");
        verify(resultSet).close();
        verify(preparedStatement).close();
        verify(connection).close();
    }

    @Test
    @DisplayName("deleteById() should execute deletion with PreparedStatement parameter")
    void testDeleteById() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeUpdate()).thenReturn(1);

        dao.deleteById(10L);

        verify(preparedStatement).setLong(1, 10L);
        verify(preparedStatement).executeUpdate();
        verify(preparedStatement).close();
        verify(connection).close();
    }

    @Test
    @DisplayName("count() should return total row count")
    void testCount() throws SQLException {
        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getLong("total")).thenReturn(42L);

        long count = dao.count();

        assertEquals(42L, count);
        verify(resultSet).close();
        verify(preparedStatement).close();
        verify(connection).close();
    }
}

