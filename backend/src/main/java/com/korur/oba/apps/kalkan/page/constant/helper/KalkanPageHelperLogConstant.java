package com.korur.oba.apps.kalkan.page.constant.helper;

/**
 * Purpose:
 * Log messages of the Kalkan page helper. Arguments are counts only, never the text of a page, which
 * can be confidential.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class KalkanPageHelperLogConstant {

    private KalkanPageHelperLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String BODIES_JOINING = "Joining the bodies of {} translations";
    public static final String BODIES_JOINED = "Joined {} bodies: {} characters";

    public static final String CLOSED_BODIES_BUILDING = "Building the bodies of {} translations with closed code blocks";
    public static final String CLOSED_BODIES_BUILT = "Built {} bodies with closed code blocks: {} got a closing fence";
}
