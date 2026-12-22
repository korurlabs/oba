package com.korur.oba.shrine.device.constant.helper;

/**
 * Purpose:
 * Log messages of the comparison of a Mac's installed profiles with the organization's profiles. They give
 * ids and counts only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceProfileStatusHelperLogConstant {

    private DeviceProfileStatusHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String STATUSES_BUILDING =
            "Comparing installed profiles: organizationProfiles={}, deviceInstalls={}, reported={}";
    public static final String STATUSES_BUILT = "Compared installed profiles: expected={}";
    public static final String STEP_STARTING = "Starting a profile comparison step: step={}";
    public static final String STEP_FINISHED = "Finished a profile comparison step: step={}";
}
