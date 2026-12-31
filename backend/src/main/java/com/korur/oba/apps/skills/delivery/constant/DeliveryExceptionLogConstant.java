package com.korur.oba.apps.skills.delivery.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a proposal from a checkout is refused.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeliveryExceptionLogConstant {

    private DeliveryExceptionLogConstant() {
    }

    public static final String PROPOSAL_FILE_PROPOSED_TWICE =
            "Refused proposal from machine {}: it names {} paths more than once";

    public static final String PROPOSAL_NO_SINGLE_ROOT_PACK_FOR_NEW_FILES =
            "Refused proposal on repository {} of organization {}: a new file at the root has {} deepest root packs";

    public static final String PROPOSAL_CHANGES_SEVERAL_PACKS =
            "Refused proposal from machine {} on release {}: it changes files of {} packs";

    public static final String PROPOSAL_RECEIVING_PACK_NOT_DELIVERED =
            "Refused proposal into pack {} on release {} of organization {}: the release does not deliver the pack";

    public static final String PROPOSAL_RECEIVING_PACK_DOES_NOT_INHERIT_FILES =
            "Refused proposal into pack {} on release {} of organization {}: it does not inherit files of {} packs";

    public static final String PROPOSAL_FILES_OUTSIDE_RECEIVING_PACK_FOLDER =
            "Refused proposal into pack {} on release {} of organization {}: files of {} packs lie outside its folder";

    public static final String PROPOSAL_PARENT_PACK_CHANGED_OVERRIDDEN_FILES =
            "Refused proposal into pack {} of organization {}: a parent pack changed {} overridden files since the release";
}
