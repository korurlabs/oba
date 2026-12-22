package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Whether a Mac found a declaration valid, as it says in its status report.
 *
 * Bigger picture:
 * Backed by the PostgreSQL enum shrine_device_declaration_validity_enum; a new constant needs a migration
 * that adds the same value. A value Apple adds later reads as UNKNOWN, so a newer Mac never fails a report.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public enum DeviceDeclarationValidity {

    // The Mac accepted the declaration.
    VALID("valid"),

    // The Mac rejected the declaration; the reasons say why.
    INVALID("invalid"),

    // The Mac has not decided, or reported a value Ulak does not know.
    UNKNOWN("unknown");

    private final String reportedValue;

    DeviceDeclarationValidity(String reportedValue) {
        this.reportedValue = reportedValue;
    }

    /**
     * Purpose:
     * Finds the validity a Mac reported by the value it sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param reportedValue the value of the status item's valid key, null when absent
     * @return the matching validity, UNKNOWN for an absent or unknown value
     */
    public static DeviceDeclarationValidity fromReportedValue(String reportedValue) {
        // Compare the value with each validity Apple defines.
        for (DeviceDeclarationValidity candidate : values()) {
            // The first validity with the same value is the one the Mac meant.
            if (candidate.reportedValue.equals(reportedValue)) {
                return candidate;
            }
        }
        return UNKNOWN;
    }
}
