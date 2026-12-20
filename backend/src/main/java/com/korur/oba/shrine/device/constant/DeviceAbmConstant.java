package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Limits and Apple's words of the Apple Business device sync.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceAbmConstant {

    private DeviceAbmConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Schedule ────────────────────────────────────────────────────────────
    // A new Mac in Apple Business gets its profile within a quarter of an hour, well before a person
    // unboxes it, at four small calls per connection.
    public static final String SYNC_CRON = "${scheduling.ulak-abm-sync.cron:0 */15 * * * *}";

    // ── Bounds per run and connection ───────────────────────────────────────
    // Pages of the device list one run reads, each up to Apple's 1000 devices; a larger list continues
    // from the stored cursor in the next run, so one run never holds the scheduler thread for long.
    public static final int MAX_PAGES_PER_RUN = 10;
    // Apple's largest batch for one profile assignment; one batch per run.
    public static final int PROFILE_BATCH_SIZE = 1000;

    // ── Apple's words ───────────────────────────────────────────────────────
    // Apple's device family of a Mac. An MDM server can also hold iPhones, iPads and Apple TVs, which
    // Ulak does not manage: they get no device row and never the Mac enrollment profile.
    public static final String DEVICE_FAMILY_MAC = "Mac";
    // A sync reports a Mac removed from the MDM server with this operation.
    public static final String OP_TYPE_DELETED = "deleted";
    // Apple reports a profile that was removed from a Mac with this status; the Mac then holds none.
    public static final String PROFILE_STATUS_REMOVED = "removed";
    // Apple's outcome of a profile assignment for one Mac that took.
    public static final String PROFILE_OUTCOME_SUCCESS = "SUCCESS";
    // Stands for the profile in the read of the waiting Macs before the connection has one.
    public static final String NO_PROFILE = "";
}
