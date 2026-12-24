package com.korur.oba.shrine.access.constant.service;

/**
 * Log messages used by the resource access checks.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ResourceAccessServiceLogConstant {

    private ResourceAccessServiceLogConstant() {
    }

    // Log message when the membership check of a resource access starts.
    public static final String MEMBERSHIP_VERIFYING =
            "Resource access membership verifying: type={}, role={}, app={}";

    // Log message when the membership check of a resource access passed.
    public static final String MEMBERSHIP_VERIFIED =
            "Resource access membership verified: type={}, role={}";
}
