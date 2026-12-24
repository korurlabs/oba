package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Whether a Mac has a device profile of its organization in the profile's current version, as its latest
 * ProfileList answer and Ulak's install record show.
 *
 * Bigger picture:
 * Only shown on the device page and never stored, so it needs no database enum.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public enum DeviceProfileState {

    // The Mac lists the profile and confirmed installing its current version.
    CURRENT,

    // The Mac lists the profile, but never confirmed installing its current version.
    OUTDATED,

    // The Mac does not list the profile in its latest ProfileList answer.
    MISSING,

    // The Mac has not answered a ProfileList yet, so nothing is known.
    NOT_REPORTED
}
