package com.crowdfund.service;

import com.crowdfund.entity.PasswordResetRequest;
import com.crowdfund.entity.ResetRequestStatus;
import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.exception.BusinessRuleException;
import com.crowdfund.repository.PasswordResetRequestRepository;
import com.crowdfund.repository.UserRepository;
import com.crowdfund.security.RateLimiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private PasswordResetRequestRepository resetRequestRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ActivityLogService activityLogService;

    @Mock
    private RateLimiterService rateLimiterService;

    private PasswordResetService passwordResetService;

    private User contributor;
    private User admin;

    @BeforeEach
    void setUp() {
        passwordResetService = new PasswordResetService(
                resetRequestRepository, userRepository, passwordEncoder, activityLogService, rateLimiterService);

        contributor = new User("Alice", "alice@example.com", "oldHash", Role.CONTRIBUTOR);
        contributor.setId(10L);

        admin = new User("Admin", "admin@crowdfund.com", "adminHash", Role.ADMIN);
        admin.setId(1L);

        lenient().when(rateLimiterService.checkRateLimit(anyString(), anyInt(), any(Duration.class)))
                .thenReturn(new RateLimiterService.RateLimitResult(true, 3, 0));
    }

    @Test
    @DisplayName("should create PENDING reset request for active non-admin user")
    void shouldCreatePendingRequestForContributor() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(contributor));
        when(resetRequestRepository.findFirstByUserAndStatusInOrderByRequestedAtDesc(
                eq(contributor), eq(List.of(ResetRequestStatus.PENDING))))
                .thenReturn(Optional.empty());

        passwordResetService.requestReset("alice@example.com", "Forgot password");

        ArgumentCaptor<PasswordResetRequest> captor = ArgumentCaptor.forClass(PasswordResetRequest.class);
        verify(resetRequestRepository).save(captor.capture());
        assertEquals(ResetRequestStatus.PENDING, captor.getValue().getStatus());
        assertEquals(contributor, captor.getValue().getUser());
    }

    @Test
    @DisplayName("should silently ignore reset requests for ADMIN accounts")
    void shouldIgnoreAdminResetRequests() {
        when(userRepository.findByEmail("admin@crowdfund.com")).thenReturn(Optional.of(admin));

        assertDoesNotThrow(() -> passwordResetService.requestReset("admin@crowdfund.com", "Admin reset"));

        verify(resetRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("should issue hashed one-time code when admin approves and complete reset")
    void shouldApproveAndCompleteReset() {
        PasswordResetRequest req = new PasswordResetRequest(contributor, "Lost access");
        req.setId(5L);

        when(resetRequestRepository.findById(5L)).thenReturn(Optional.of(req));
        when(resetRequestRepository.save(any(PasswordResetRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        String rawCode = passwordResetService.approveRequest(5L, admin);

        assertNotNull(rawCode);
        assertEquals(8, rawCode.length());
        assertEquals(ResetRequestStatus.APPROVED, req.getStatus());
        assertNotNull(req.getTokenHash());
        assertNotEquals(rawCode, req.getTokenHash());
        assertTrue(req.getExpiresAt().isAfter(LocalDateTime.now()));

        // Now complete reset with the issued code
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(contributor));
        when(resetRequestRepository.findFirstByUserAndStatusInOrderByRequestedAtDesc(
                eq(contributor), eq(List.of(ResetRequestStatus.APPROVED))))
                .thenReturn(Optional.of(req));
        when(passwordEncoder.encode("newPass123")).thenReturn("bcryptNewHash");

        passwordResetService.completeReset("alice@example.com", rawCode.toLowerCase(), "newPass123");

        assertEquals("bcryptNewHash", contributor.getPasswordHash());
        assertEquals(ResetRequestStatus.COMPLETED, req.getStatus());
        assertNull(req.getTokenHash());
        verify(userRepository).save(contributor);
    }

    @Test
    @DisplayName("should block non-admin from approving reset requests")
    void shouldBlockNonAdminFromApproving() {
        assertThrows(BusinessRuleException.class, () ->
                passwordResetService.approveRequest(5L, contributor));
    }

    @Test
    @DisplayName("should reject invalid or expired reset code and block ADMIN completion")
    void shouldRejectInvalidCodeAndAdminCompletion() {
        PasswordResetRequest req = new PasswordResetRequest(contributor, "Test");
        req.setStatus(ResetRequestStatus.APPROVED);
        req.setTokenHash("0000000000000000000000000000000000000000000000000000000000000000");
        req.setExpiresAt(LocalDateTime.now().plusMinutes(15));

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(contributor));
        when(resetRequestRepository.findFirstByUserAndStatusInOrderByRequestedAtDesc(
                eq(contributor), eq(List.of(ResetRequestStatus.APPROVED))))
                .thenReturn(Optional.of(req));

        assertThrows(BusinessRuleException.class, () ->
                passwordResetService.completeReset("alice@example.com", "WRONGCOD", "newPass123"));

        when(userRepository.findByEmail("admin@crowdfund.com")).thenReturn(Optional.of(admin));
        assertThrows(BusinessRuleException.class, () ->
                passwordResetService.completeReset("admin@crowdfund.com", "ANYCODE1", "newPass123"));
    }

    @Test
    @DisplayName("should lock out reset request after 5 failed guesses and declare noRollbackFor")
    void shouldLockOutAfterFiveFailedGuesses() throws Exception {
        var method = PasswordResetService.class.getMethod("completeReset", String.class, String.class, String.class);
        var tx = method.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertNotNull(tx);
        assertTrue(List.of(tx.noRollbackFor()).contains(BusinessRuleException.class));

        PasswordResetRequest req = new PasswordResetRequest(contributor, "Locked test");
        req.setStatus(ResetRequestStatus.APPROVED);
        req.setTokenHash("0000000000000000000000000000000000000000000000000000000000000000");
        req.setExpiresAt(LocalDateTime.now().plusMinutes(15));

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(contributor));
        when(resetRequestRepository.findFirstByUserAndStatusInOrderByRequestedAtDesc(
                eq(contributor), eq(List.of(ResetRequestStatus.APPROVED))))
                .thenReturn(Optional.of(req));

        for (int i = 1; i <= 5; i++) {
            assertThrows(BusinessRuleException.class, () ->
                    passwordResetService.completeReset("alice@example.com", "BADCODE1", "newPass123"));
        }

        assertEquals(5, req.getFailedAttempts());
        assertEquals(ResetRequestStatus.REJECTED, req.getStatus());
        assertNull(req.getTokenHash());
    }
}
