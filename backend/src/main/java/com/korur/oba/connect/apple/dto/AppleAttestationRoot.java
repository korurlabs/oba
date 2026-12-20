package com.korur.oba.connect.apple.dto;

// 3. Java SDK
import java.security.cert.X509Certificate;

/**
 * The only trust anchor of a Mac's device attestation: Apple's Enterprise Attestation Root CA, read from
 * the bundled DER and checked by fingerprint at start.
 *
 * @param certificate the root certificate
 */
public record AppleAttestationRoot(X509Certificate certificate) {
}
