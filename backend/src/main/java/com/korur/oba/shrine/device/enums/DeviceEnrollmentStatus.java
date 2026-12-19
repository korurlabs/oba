package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Where one management identity of a Mac stands, from the issued certificate to the end of its use.
 *
 * Bigger picture:
 * An enrollment moves forward only: PENDING, AUTHENTICATED, ACTIVE, then INACTIVE, which never changes
 * again. A renewal may go from PENDING or AUTHENTICATED straight to ACTIVE, because macOS may switch to
 * the new certificate without sending Authenticate. A device has at most one ACTIVE enrollment, the one
 * its commands go to. Backed by the PostgreSQL enum shrine_device_enrollment_status_enum; a new constant
 * needs a migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum DeviceEnrollmentStatus {

    // The certificate was issued to the Mac; it has not yet used it.
    PENDING,

    // The Mac sent Authenticate with the serial and UDID it attested at issuance.
    AUTHENTICATED,

    // The Mac is managed under this identity: it checks in and receives commands.
    ACTIVE,

    // The identity is no longer in use; the row stays as the device's history.
    INACTIVE
}
