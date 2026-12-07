package com.crowdfund.util;

import com.crowdfund.exception.BusinessRuleException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Enterprise utility for rigorous input validation, sanitization,
 * and XSS / injection / ReDoS defense.
 */
public final class InputSanitizer {

    private static final int MAX_SANITIZE_LENGTH = 20_000;
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^<>]{0,2000}>");
    private static final Pattern DANGEROUS_ATTRIBUTES = Pattern.compile("(?i)(javascript:|vbscript:|onerror|onload|onclick|onmouseover|eval\\()");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-zA-Z0-9_+&*-]+(?:\\.[a-zA-Z0-9_+&*-]+)*@(?:[a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,7}$");
    private static final Pattern SAFE_UPLOAD_IMAGE_PATH = Pattern.compile("^/uploads/campaigns/[a-zA-Z0-9._-]+$");

    private InputSanitizer() {
        // utility class
    }

    /**
     * Sanitizes plain text in linear time by removing script/style blocks,
     * HTML markup, dangerous attributes, and leading/trailing whitespace.
     */
    public static String sanitizeText(String input) {
        if (input == null) {
            return null;
        }
        String bounded = input.length() > MAX_SANITIZE_LENGTH
                ? input.substring(0, MAX_SANITIZE_LENGTH)
                : input;

        String cleaned = stripTagBlocks(bounded, "script");
        cleaned = stripTagBlocks(cleaned, "style");
        cleaned = HTML_TAG_PATTERN.matcher(cleaned).replaceAll("");
        cleaned = DANGEROUS_ATTRIBUTES.matcher(cleaned).replaceAll("");
        return cleaned.trim();
    }

    /**
     * Linear-time O(N) removal of &lt;tag...&gt;...&lt;/tag&gt; blocks without regex backtracking.
     */
    private static String stripTagBlocks(String input, String tagName) {
        String lower = input.toLowerCase(Locale.ROOT);
        String openPrefix = "<" + tagName;
        String closeTag = "</" + tagName + ">";

        StringBuilder sb = new StringBuilder(input.length());
        int idx = 0;
        while (idx < input.length()) {
            int start = lower.indexOf(openPrefix, idx);
            if (start < 0) {
                sb.append(input, idx, input.length());
                break;
            }
            sb.append(input, idx, start);
            int end = lower.indexOf(closeTag, start + openPrefix.length());
            if (end < 0) {
                // Unclosed script/style tag: drop remainder safely
                break;
            }
            idx = end + closeTag.length();
        }
        return sb.toString();
    }

    /**
     * Validates that a string is non-empty, within bounds, and contains no dangerous content.
     */
    public static String validateAndSanitize(String fieldName, String value, int minLen, int maxLen) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessRuleException(fieldName + " is required and cannot be blank.");
        }
        String sanitized = sanitizeText(value);
        if (sanitized.length() < minLen || sanitized.length() > maxLen) {
            throw new BusinessRuleException(fieldName + " must be between " + minLen + " and " + maxLen + " characters.");
        }
        return sanitized;
    }

    /**
     * Validates that a campaign image URL is either a safe local upload path or an HTTPS URL.
     */
    public static String validateSafeImageUrl(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) {
            return null;
        }
        String trimmed = imageUrl.trim();
        if (trimmed.length() > 500 || trimmed.contains("..") || trimmed.contains("\\") || trimmed.chars().anyMatch(Character::isWhitespace)) {
            throw new BusinessRuleException("Invalid campaign image URL.");
        }
        if (SAFE_UPLOAD_IMAGE_PATH.matcher(trimmed).matches()) {
            return trimmed;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://") && lower.length() > 8) {
            return trimmed;
        }
        throw new BusinessRuleException("Campaign image URL must be an uploaded campaign image or an HTTPS URL.");
    }

    /**
     * Strict email validation.
     */
    public static String validateEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new BusinessRuleException("Email address is required.");
        }
        String cleanEmail = email.trim().toLowerCase(Locale.ROOT);
        if (cleanEmail.length() > 150 || !EMAIL_PATTERN.matcher(cleanEmail).matches()) {
            throw new BusinessRuleException("Please provide a valid, well-formed email address.");
        }
        return cleanEmail;
    }

    /**
     * Password validation: minimum 6 characters, maximum 128 characters, non-blank.
     */
    public static void validatePasswordStrength(String password) {
        if (password == null || password.trim().length() < 6 || password.length() > 128) {
            throw new BusinessRuleException("Password must be between 6 and 128 characters long.");
        }
    }

    /**
     * Monetary amount validation.
     */
    public static BigDecimal validateAmount(String fieldName, BigDecimal amount, BigDecimal min, BigDecimal max) {
        if (amount == null) {
            throw new BusinessRuleException(fieldName + " is required.");
        }
        if (amount.scale() > 2) {
            throw new BusinessRuleException(fieldName + " cannot have more than 2 decimal places.");
        }
        if (min != null && amount.compareTo(min) < 0) {
            throw new BusinessRuleException(fieldName + " must be at least " + min.toPlainString());
        }
        if (max != null && amount.compareTo(max) > 0) {
            throw new BusinessRuleException(fieldName + " cannot exceed " + max.toPlainString());
        }
        return amount;
    }

    /**
     * Validates a campaign deadline date.
     */
    public static void validateFutureDeadline(LocalDate deadline, int maxDays) {
        if (deadline == null) {
            throw new BusinessRuleException("Deadline date is required.");
        }
        LocalDate now = LocalDate.now();
        if (!deadline.isAfter(now)) {
            throw new BusinessRuleException("Campaign deadline must be at least one day in the future.");
        }
        if (deadline.isAfter(now.plusDays(maxDays))) {
            throw new BusinessRuleException("Campaign duration cannot exceed " + maxDays + " days.");
        }
    }
}
