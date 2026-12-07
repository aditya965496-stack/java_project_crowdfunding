package com.crowdfund.config;

import com.crowdfund.dao.jdbc.SchemaMaintenanceJdbcDao;
import com.crowdfund.entity.*;
import com.crowdfund.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Initializes core platform configuration, administrative credentials,
 * delegates schema maintenance to {@link SchemaMaintenanceJdbcDao},
 * and seeds sample pending UPI payment records.
 */
@Configuration
public class CoreDataInitializer {

    private static final Logger log = LoggerFactory.getLogger(CoreDataInitializer.class);

    @Value("${crowdfund.security.admin.email}")
    private String adminEmail;

    @Value("${crowdfund.security.admin.password}")
    private String adminPassword;

    @Value("${crowdfund.seed.default-user-password:}")
    private String defaultUserPassword;

    @Bean
    @Order(1)
    CommandLineRunner initCoreData(UserRepository userRepo,
                                  CampaignRepository campaignRepo,
                                  ContributionRepository contribRepo,
                                  SystemSettingRepository settingRepo,
                                  ActivityLogRepository logRepo,
                                  PasswordEncoder encoder,
                                  SchemaMaintenanceJdbcDao schemaMaintenanceJdbcDao,
                                  TransactionTemplate txTemplate) {
        return args -> {
            // ── Patch H2 Enum Check Constraints via DAO ──────────────
            schemaMaintenanceJdbcDao.patchContributionStatusConstraints();

            txTemplate.executeWithoutResult(status -> {
                // ── System Settings ──────────────────────────────────
                ensureSetting(settingRepo, "platform.name", "CrowdFund");
                ensureSetting(settingRepo, "min.contribution.amount", "5.00");
                ensureSetting(settingRepo, "max.campaign.duration.days", "365");
                ensureSetting(settingRepo, "platform.fee.percentage", "5.00");

                // ── Core Initial Administrator ───────────────────────
                if (adminEmail != null && !adminEmail.isBlank() && adminPassword != null && !adminPassword.isBlank()) {
                    String normalizedAdminEmail = adminEmail.trim().toLowerCase();
                    userRepo.findByEmail(normalizedAdminEmail).ifPresentOrElse(admin -> {
                        admin.setPasswordHash(encoder.encode(adminPassword));
                        admin.setActive(true);
                        admin.setRole(Role.ADMIN);
                        userRepo.save(admin);
                        log.info("Synchronized administrator credentials for: {}", normalizedAdminEmail);
                    }, () -> {
                        User admin = new User("System Administrator", normalizedAdminEmail,
                                encoder.encode(adminPassword), Role.ADMIN);
                        admin = userRepo.save(admin);
                        logRepo.save(new ActivityLog("SYSTEM", "Initialized root administrator account", admin));
                        log.info("Initialized root administrator: {}", normalizedAdminEmail);
                    });
                } else {
                    log.warn("Admin bootstrap credentials not configured; skipping root admin sync.");
                }

                // ── Default Creators & Contributors ────────────────────
                if (defaultUserPassword != null && !defaultUserPassword.isBlank()) {
                    ensureUser(userRepo, logRepo, encoder, "Aditya", "aditya@crowdfund.com", defaultUserPassword, Role.CREATOR);
                    ensureUser(userRepo, logRepo, encoder, "Anand Kumar", "anand.kumar@crowdfund.com", defaultUserPassword, Role.CREATOR);
                    ensureUser(userRepo, logRepo, encoder, "Netra Lakhera", "netra.lakhera@crowdfund.com", defaultUserPassword, Role.CONTRIBUTOR);
                    ensureUser(userRepo, logRepo, encoder, "Sakshi", "sakshi@crowdfund.com", defaultUserPassword, Role.CONTRIBUTOR);
                }

                // ── Sample Pending UPI Payment for Admin Portal verification ──
                try {
                    if (contribRepo.findByIdempotencyKey("IDEM-UPI-DEMO-VERIFY1").isEmpty()) {
                        List<Campaign> campaigns = campaignRepo.findByStatus(CampaignStatus.ACTIVE, Pageable.unpaged()).getContent();
                        List<User> contributors = userRepo.findByRole(Role.CONTRIBUTOR);

                        if (!campaigns.isEmpty() && !contributors.isEmpty()) {
                            Campaign campaign = campaigns.get(0);
                            User contributor = contributors.get(0);

                            Contribution pendingContrib = new Contribution();
                            pendingContrib.setCampaign(campaign);
                            pendingContrib.setContributor(contributor);
                            pendingContrib.setAmount(new BigDecimal("1500.00"));
                            pendingContrib.setPaymentMethod("UPI");
                            pendingContrib.setUpiId("adityalive49@oksbi");
                            pendingContrib.setUtrNumber("428791028374");
                            pendingContrib.setPaymentScreenshotPath("/uploads/payments/sample_upi_receipt.png");
                            pendingContrib.setTransactionId("UPI-DEMO-VERIFY1");
                            pendingContrib.setIdempotencyKey("IDEM-UPI-DEMO-VERIFY1");
                            pendingContrib.setStatus(ContributionStatus.PENDING_VERIFICATION);
                            pendingContrib.setContributedAt(LocalDateTime.now().minusMinutes(25));
                            contribRepo.save(pendingContrib);

                            log.info("Seeded sample pending UPI contribution with UTR: 428791028374 for Admin verification");
                        }
                    }
                } catch (Exception e) {
                    log.warn("Sample pending payment init notice: {}", e.getMessage());
                }
            });
        };
    }

    private void ensureUser(UserRepository userRepo, ActivityLogRepository logRepo,
                            PasswordEncoder encoder, String name, String email,
                            String rawPassword, Role role) {
        String normalizedEmail = email.trim().toLowerCase();
        if (userRepo.findByEmail(normalizedEmail).isEmpty()) {
            User user = new User(name, normalizedEmail, encoder.encode(rawPassword), role);
            user = userRepo.save(user);
            logRepo.save(new ActivityLog("USER_CREATED",
                    "Seeded " + role.name() + " user: " + name + " (" + normalizedEmail + ")", user));
            log.info("Created {} user: {} ({})", role, name, normalizedEmail);
        }
    }

    private void ensureSetting(SystemSettingRepository repo, String key, String defaultValue) {
        if (!repo.existsBySettingKey(key)) {
            repo.save(new SystemSetting(key, defaultValue));
        }
    }
}
