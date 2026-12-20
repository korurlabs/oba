package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * What an MDM push needs from an ACTIVE enrollment: the token that addresses the Mac and the magic the
 * Mac expects in the push.
 *
 * Bigger picture:
 * Both values are secrets of the Mac, so toString names only the enrollment and a log of the record never
 * prints them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param enrollmentId the enrollment the push wakes
 * @param pushToken    the APNs device token of the enrollment
 * @param pushMagic    the value the Mac expects in every push it accepts
 */
public record DevicePushTarget(UUID enrollmentId, String pushToken, String pushMagic) {

    @Override
    public String toString() {
        return "DevicePushTarget[enrollmentId=" + enrollmentId + "]";
    }
}
