package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * The kinds of inventory answer Ulak keeps for a Mac, one stored row per device and kind.
 *
 * Bigger picture:
 * Each kind is the answer to one MDM command or one part of the declarative management status report,
 * and each keeps only the allowlisted fields of that answer. Backed by the PostgreSQL enum shrine_device_inventory_kind_enum; a new constant needs a
 * migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public enum DeviceInventoryKind {

    // The DeviceInformation answer: model, serial number, macOS version and build, and name.
    DEVICE_INFORMATION,

    // The SecurityInfo answer: FileVault, firewall and System Integrity Protection state.
    SECURITY_INFO,

    // The ProfileList answer: the PayloadIdentifier of each profile installed on the Mac.
    PROFILE_LIST,

    // The declarative management status report: the update's install state, the pending and the running version.
    SOFTWARE_UPDATE
}
