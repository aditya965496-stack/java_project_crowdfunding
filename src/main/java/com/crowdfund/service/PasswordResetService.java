package com.crowdfund.service;

import com.crowdfund.entity.PasswordResetRequest;
import com.crowdfund.entity.ResetRequestStatus;
import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.exception.BusinessRuleException;
import com.crowdfund.exception.ResourceNotFoundException;
import com.crowdfund.repository.PasswordResetRequestRepository;
import com.crowdfund.repository.UserRepository;
import com.crowdfund.security.RateLimiterService;
import com.crowdfund.util.InputSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Manages admin-approved password resets exclusively for non-admin users (CREATOR and CONTRIBUTOR).
 * Admin accounts are explicitly blocked from self-service or portal reset requests.
 */
@Service
@Transactional
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;
    private static final int CODE_TTL_MINUTES = 30;
    static final int MAX_FAILED_ATTEMPTS = 5;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PasswordResetRequestRepository resetRequestRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ActivityLogService activityLogService;
    private final RateLimiterService rateLimiterService;

    public PasswordResetService(PasswordResetRequestRepository resetRequestRepository,
                                UserRepository userRepository,
                                PasswordEncoder passwordEncoder,
                                ActivityLogService activityLogService,
                                RateLimiterService rateLimiterService) {
        this.resetRequestRepository = resetRequestRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.activityLogService = activityLogService;
        this.rateLimiterService = rateLimiterService;
    }

    /**
     * Submits a password reset request for a non-admin active user.
     * Silently ignores unknown, inactive, or ADMIN accounts to prevent account enumeration.
     */
    public void requestReset(String email, String reason) {
        String cleanEmail = InputSanitizer.validateEmail(email);

        RateLimiterService.RateLimitResult limit = rateLimiterService.checkRateLimit(
                "pwd-reset-req:" + cleanEmail, 3, Duration.ofMinutes(5));
        if (!limit.isAllowed()) {
            throw new BusinessRuleException(
                    "Too many reset requests. Please try again in " + limit.getRetryAfterSeconds() + " seconds.");
        }

        Optional<User> userOpt = userRepository.findByEmail(cleanEmail);
        if (userOpt.isEmpty()) {
            return;
        }

        User user = userOpt.get();
        if (!user.isActive() || user.getRole() == Role.ADMIN) {
            if (user.getRole() == Role.ADMIN) {
                log.warn("Ignored self-service password reset attempt for ADMIN account: {}", cleanEmail);
            }
            return;
        }

        String cleanReason = (reason != null && !reason.isBlank())
                ? InputSanitizer.sanitizeText(reason)
                : null;
        if (cleanReason != null && cleanReason.length() > 500) {
            cleanReason = cleanReason.substring(0, 500);
        }

        Optional<PasswordResetRequest> existingPending = resetRequestRepository
                .findFirstByUserAndStatusInOrderByRequestedAtDesc(user, List.of(ResetRequestStatus.PENDING));

        if (existingPending.isPresent()) {
            PasswordResetRequest req = existingPending.get();
            if (cleanReason != null) {
                req.setReason(cleanReason);
            }
            req.setRequestedAt(LocalDateTime.now());
            resetRequestRepository.save(req);
            return;
        }

        PasswordResetRequest req = new PasswordResetRequest(user, cleanReason);
        resetRequestRepository.save(req);
        activityLogService.log("PASSWORD_RESET_REQUESTED",
                "Password reset requested by " + user.getEmail(), user);
        log.info("Password reset request created for non-admin user: {}", user.getEmail());
    }

    /**
     * Admin approves a pending reset request and generates a single-use 8-character code
     * valid for 30 minutes. Returns the plaintext code once for admin handoff.
     */
    public String approveRequest(Long requestId, User admin) {
        requireAdmin(admin);

        PasswordResetRequest req = resetRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("PasswordResetRequest", requestId));

        if (req.getStatus() != ResetRequestStatus.PENDING) {
            throw new BusinessRuleException("Only pending reset requests can be approved.");
        }
        if (req.getUser() == null || req.getUser().getRole() == Role.ADMIN) {
            throw new BusinessRuleException("Administrator accounts cannot be reset through user reset requests.");
        }

        String rawCode = generateResetCode();
        req.setTokenHash(sha256Hex(rawCode));
        req.setStatus(ResetRequestStatus.APPROVED);
        req.setReviewedBy(admin);
        req.setReviewedAt(LocalDateTime.now());
        req.setExpiresAt(LocalDateTime.now().plusMinutes(CODE_TTL_MINUTES));
        resetRequestRepository.save(req);

        activityLogService.log("PASSWORD_RESET_APPROVED",
                "Admin " + admin.getName() + " approved password reset for " + req.getUser().getEmail(),
                admin);
        log.info("Admin {} approved password reset request {} for {}", admin.getEmail(), requestId, req.getUser().getEmail());

        return rawCode;
    }

    /**
     * Admin rejects a pending reset request.
     */
    public void rejectRequest(Long requestId, User admin) {
        requireAdmin(admin);

        PasswordResetRequest req = resetRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("PasswordResetRequest", requestId));

        if (req.getStatus() != ResetRequestStatus.PENDING) {
            throw new BusinessRuleException("Only pending reset requests can be rejected.");
        }

        req.setStatus(ResetRequestStatus.REJECTED);
        req.setTokenHash(null);
        req.setReviewedBy(admin);
        req.setReviewedAt(LocalDateTime.now());
        resetRequestRepository.save(req);

        activityLogService.log("PASSWORD_RESET_REJECTED",
                "Admin " + admin.getName() + " rejected password reset for " + req.getUser().getEmail(),
                admin);
    }

    /**
     * Completes a password reset using an admin-issued one-time code.
     * Explicitly blocks ADMIN accounts and locks out after 5 wrong guesses.
     */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public void completeReset(String email, String resetCode, String newPassword) {
        String cleanEmail = InputSanitizer.validateEmail(email);

        if (resetCode == null || resetCode.isBlank()) {
            throw new BusinessRuleException("Reset code is required.");
        }
        InputSanitizer.validatePasswordStrength(newPassword);

        String attemptKey = "pwd-reset-verify:" + cleanEmail;
        RateLimiterService.RateLimitResult limit = rateLimiterService.checkRateLimit(
                attemptKey, 5, Duration.ofMinutes(5));
        if (!limit.isAllowed()) {
            throw new BusinessRuleException(
                    "Too many invalid reset attempts. Please try again in " + limit.getRetryAfterSeconds() + " seconds.");
        }

        User user = userRepository.findByEmail(cleanEmail)
                .orElseThrow(() -> new BusinessRuleException("Invalid or expired reset code."));

        if (!user.isActive() || user.getRole() == Role.ADMIN) {
            throw new BusinessRuleException("Invalid or expired reset code.");
        }

        PasswordResetRequest req = resetRequestRepository
                .findFirstByUserAndStatusInOrderByRequestedAtDesc(user, List.of(ResetRequestStatus.APPROVED))
                .orElseThrow(() -> new BusinessRuleException("Invalid or expired reset code."));

        if (req.getExpiresAt() == null || req.getExpiresAt().isBefore(LocalDateTime.now())
                || req.getTokenHash() == null || req.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            req.setStatus(ResetRequestStatus.REJECTED);
            req.setTokenHash(null);
            resetRequestRepository.save(req);
            throw new BusinessRuleException("This reset code has expired or is locked. Please submit a new request.");
        }

        String normalizedCode = resetCode.trim().toUpperCase();
        String suppliedHash = sha256Hex(normalizedCode);
        boolean matches = MessageDigest.isEqual(
                suppliedHash.getBytes(StandardCharsets.UTF_8),
                req.getTokenHash().getBytes(StandardCharsets.UTF_8));

        if (!matches) {
            int attempts = req.getFailedAttempts() + 1;
            req.setFailedAttempts(attempts);
            if (attempts >= MAX_FAILED_ATTEMPTS) {
                req.setStatus(ResetRequestStatus.REJECTED);
                req.setTokenHash(null);
            }
            resetRequestRepository.save(req);
            throw new BusinessRuleException("Invalid or expired reset code.");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        req.setStatus(ResetRequestStatus.COMPLETED);
        req.setTokenHash(null);
        req.setCompletedAt(LocalDateTime.now());
        resetRequestRepository.save(req);

        rateLimiterService.reset(attemptKey);
        activityLogService.log("PASSWORD_RESET_COMPLETED",
                "Password reset completed for " + user.getEmail(), user);
        log.info("Password reset completed for user: {}", user.getEmail());
    }

    @Transactional(readOnly = true)
    public List<PasswordResetRequest> findPendingRequests() {
        return resetRequestRepository.findByStatusOrderByRequestedAtDesc(ResetRequestStatus.PENDING);
    }

    @Transactional(readOnly = true)
    public List<PasswordResetRequest> findAllRequests() {
        return resetRequestRepository.findAllByOrderByRequestedAtDesc();
    }

    @Transactional(readOnly = true)
    public long countPendingRequests() {
        return resetRequestRepository.countByStatus(ResetRequestStatus.PENDING);
    }

    private static void requireAdmin(User admin) {
        if (admin == null || admin.getRole() != Role.ADMIN) {
            throw new BusinessRuleException("Only administrators can manage password reset requests.");
        }
    }

    private static String generateResetCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(CODE_ALPHABET.charAt(SECURE_RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
