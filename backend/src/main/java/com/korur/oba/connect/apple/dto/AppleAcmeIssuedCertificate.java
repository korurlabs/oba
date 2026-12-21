package com.korur.oba.connect.apple.dto;

// 3. Java SDK
import java.time.Instant;

/**
 * A Mac identity certificate just signed by the connection's device CA.
 *
 * @param chainPem          the certificate and the device CA certificate, PEM, leaf first
 * @param certificateSha256 SHA-256 of the certificate DER, lowercase hex, the fingerprint the enrollment binds
 * @param notAfter          when the certificate expires
 */
public record AppleAcmeIssuedCertificate(String chainPem, String certificateSha256, Instant notAfter) {
}
