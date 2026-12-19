package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Why a device enrollment became INACTIVE.
 *
 * Bigger picture:
 * Set together with the deactivation time exactly when the enrollment becomes INACTIVE, so the
 * history of a Mac says how each of its identities ended. Backed by the PostgreSQL enum
 * shrine_device_deactivation_reason_enum; a new constant needs a migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum DeviceDeactivationReason {

    // The Mac reported that its management profile was removed.
    CHECKED_OUT,

    // The Mac acknowledged the removal of its management profile that an admin asked for.
    REMOVED,

    // The Mac acknowledged an erase.
    ERASED,

    // A newer enrollment of the device, made by enrolling again, became ACTIVE.
    REPLACED,

    // The renewal of this enrollment became ACTIVE.
    RENEWED,

    // A renewal that was never used within its validity ended.
    EXPIRED,

    // An owner ended the enrollment of a Mac that never acknowledged its removal.
    FORCED,

    // An enrollment that never became ACTIVE ended because its device was deactivated.
    VOIDED
}
