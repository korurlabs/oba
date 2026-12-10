package com.korur.oba.apps.kaya.delivery.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a proposal into a chosen pack is refused.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeliveryExceptionLogConstant {

    private DeliveryExceptionLogConstant() {
    }

    public static final String PROPOSAL_TARGET_PACK_REFUSED =
            "Refused proposal into pack {} on release {} of organization {}: it cannot hold paths of {} packs";
}
