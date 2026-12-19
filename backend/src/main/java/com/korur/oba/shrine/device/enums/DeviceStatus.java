package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Where a managed Mac stands in its management lifecycle.
 *
 * Bigger picture:
 * The status says whether Ulak manages the Mac today; the enrollment that proves it lives in its own
 * row, so a Mac that is wiped and enrolled again keeps one device with a history of enrollments.
 * Backed by the PostgreSQL enum shrine_device_status_enum; a new constant needs a migration that adds
 * the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
public enum DeviceStatus {

    // The Mac started an enrollment that has not completed, so it takes no commands yet.
    PENDING,

    // The Mac is managed: it checks in and receives commands and the baseline.
    ENROLLED,

    // Management ended; the row stays so the organization keeps the Mac's history.
    UNENROLLED
}
