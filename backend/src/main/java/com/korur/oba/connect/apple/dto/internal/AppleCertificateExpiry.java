package com.korur.oba.connect.apple.dto.internal;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleCertificateRole;

/**
 * When a configured certificate of Ulak stops being valid, so it can be renewed in time.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 *
 * @param role     the certificate's role
 * @param notAfter the last instant the certificate is valid, in UTC
 */
public record AppleCertificateExpiry(AppleCertificateRole role, Instant notAfter) {
}
