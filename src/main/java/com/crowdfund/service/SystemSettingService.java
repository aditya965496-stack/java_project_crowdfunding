package com.crowdfund.service;

import com.crowdfund.entity.SystemSetting;
import com.crowdfund.exception.BusinessRuleException;
import com.crowdfund.repository.SystemSettingRepository;
import com.crowdfund.util.InputSanitizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Manages platform-wide configuration settings.
 * <p>
 * Settings are stored as key-value pairs. Defaults are seeded at
 * startup by the data initialiser.
 * </p>
 */
@Service
@Transactional
public class SystemSettingService {

    private final SystemSettingRepository settingRepository;

    public SystemSettingService(SystemSettingRepository settingRepository) {
        this.settingRepository = settingRepository;
    }

    @Transactional(readOnly = true)
    public Optional<String> getValue(String key) {
        return settingRepository.findBySettingKey(key)
                .map(setting -> setting.getSettingValue());
    }

    @Transactional(readOnly = true)
    public String getValueOrDefault(String key, String defaultValue) {
        return getValue(key).orElse(defaultValue);
    }

    /**
     * Returns the minimum contribution amount set by the admin.
     * Falls back to 1.00 if not configured.
     */
    @Transactional(readOnly = true)
    public BigDecimal getMinContributionAmount() {
        String val = getValueOrDefault("min.contribution.amount", "1.00");
        return new BigDecimal(val);
    }

    @Transactional(readOnly = true)
    public int getMaxCampaignDurationDays() {
        String val = getValueOrDefault("max.campaign.duration.days", "365");
        return Integer.parseInt(val);
    }

    @Transactional(readOnly = true)
    public BigDecimal getPlatformFeePercentage() {
        String val = getValueOrDefault("platform.fee.percentage", "5.00");
        return new BigDecimal(val);
    }

    @Transactional(readOnly = true)
    public String getPlatformName() {
        return getValueOrDefault("platform.name", "CrowdFund");
    }

    public SystemSetting saveSetting(String key, String value) {
        if (key == null || key.isBlank()) {
            throw new BusinessRuleException("Setting key is required.");
        }
        String cleanKey = key.trim();
        String cleanValue = validateSettingValue(cleanKey, value);
        SystemSetting setting = settingRepository.findBySettingKey(cleanKey)
                .orElse(new SystemSetting(cleanKey, cleanValue));
        setting.setSettingValue(cleanValue);
        return settingRepository.save(setting);
    }

    private String validateSettingValue(String key, String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessRuleException("Value for '" + key + "' cannot be blank.");
        }
        String trimmed = value.trim();
        switch (key) {
            case "min.contribution.amount" -> {
                BigDecimal amount = parseDecimal(key, trimmed);
                InputSanitizer.validateAmount("Minimum contribution", amount,
                        new BigDecimal("1.00"), new BigDecimal("1000000.00"));
                return amount.toPlainString();
            }
            case "max.campaign.duration.days" -> {
                int days;
                try {
                    days = Integer.parseInt(trimmed);
                } catch (NumberFormatException e) {
                    throw new BusinessRuleException("Maximum campaign duration must be a whole number.");
                }
                if (days < 1 || days > 3650) {
                    throw new BusinessRuleException("Maximum campaign duration must be between 1 and 3650 days.");
                }
                return String.valueOf(days);
            }
            case "platform.fee.percentage" -> {
                BigDecimal fee = parseDecimal(key, trimmed);
                InputSanitizer.validateAmount("Platform fee", fee,
                        BigDecimal.ZERO, new BigDecimal("50.00"));
                return fee.toPlainString();
            }
            case "platform.name" -> {
                return InputSanitizer.validateAndSanitize("Platform name", trimmed, 2, 100);
            }
            default -> {
                return InputSanitizer.sanitizeText(trimmed);
            }
        }
    }

    private BigDecimal parseDecimal(String key, String raw) {
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new BusinessRuleException("Value for '" + key + "' must be a valid decimal number.");
        }
    }

    @Transactional(readOnly = true)
    public List<SystemSetting> getAllSettings() {
        return settingRepository.findAll();
    }
}
