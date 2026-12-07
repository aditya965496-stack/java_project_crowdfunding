package com.crowdfund.dao.jdbc;

import com.crowdfund.exception.DatabaseOperationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DatabaseConnectionManagerTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private DatabaseMetaData metaData;

    private DatabaseConnectionManager connectionManager;

    @BeforeEach
    void setUp() {
        connectionManager = new DatabaseConnectionManager(dataSource);
    }

    @Test
    @DisplayName("getConnection() should return connection from DataSource")
    void shouldGetConnection() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);

        Connection result = connectionManager.getConnection();
        assertSame(connection, result);
        verify(dataSource).getConnection();
    }

    @Test
    @DisplayName("testConnectivity() should return true on valid connection and close it via try-with-resources")
    void testConnectivitySuccess() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("H2");

        boolean result = connectionManager.testConnectivity();

        assertTrue(result);
        verify(connection).close(); // Ensures try-with-resources closed connection
    }

    @Test
    @DisplayName("testConnectivity() should return false on SQLException and not leak")
    void testConnectivityFailure() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        boolean result = connectionManager.testConnectivity();

        assertFalse(result);
    }

    @Test
    @DisplayName("executeInTransaction() should commit on success and close connection via try-with-resources")
    void executeInTransactionSuccess() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);

        String result = connectionManager.executeInTransaction(conn -> {
            assertSame(connection, conn);
            return "SUCCESS";
        });

        assertEquals("SUCCESS", result);
        verify(connection).setAutoCommit(false);
        verify(connection).commit();
        verify(connection).setAutoCommit(true);
        verify(connection).close(); // Ensures try-with-resources properly invoked close()
    }

    @Test
    @DisplayName("executeInTransaction() should rollback on exception and still close connection via try-with-resources")
    void executeInTransactionRollback() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);

        assertThrows(DatabaseOperationException.class, () ->
                connectionManager.executeInTransaction(conn -> {
                    throw new RuntimeException("Simulated failure in business operation");
                })
        );

        verify(connection).setAutoCommit(false);
        verify(connection).rollback();
        verify(connection).close(); // Crucial: try-with-resources ensures close even on error
    }
}

