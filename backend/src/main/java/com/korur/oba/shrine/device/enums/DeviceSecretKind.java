package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Which secret of a Mac an OWNER revealed.
 *
 * Bigger picture:
 * Both kinds share one reveal budget per organization. Backed by the PostgreSQL enum
 * shrine_device_secret_kind_enum; a new constant needs a migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum DeviceSecretKind {

    // The FileVault personal recovery key that unlocks the Mac's disk.
    FILEVAULT_KEY,

    // The six-digit PIN that unlocks a Mac locked as lost.
    LOCK_PIN
}
