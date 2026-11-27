package com.crowdfund.entity;

/**
 * Lifecycle states for an admin-approved user password reset request.
 */
public enum ResetRequestStatus {
    PENDING,
    APPROVED,
    COMPLETED,
    REJECTED
}
