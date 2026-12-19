package com.korur.oba.connect.apple.dto.internal;

// 3. Java SDK
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleCertificateRole;

/**
 * A certificate of Ulak with its private key, read once at startup and proven to belong together.
 * toString names only the role, so the key never reaches a log line.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 *
 * @param role        what the pair is used for
 * @param certificate the certificate
 * @param privateKey  the private key of the certificate
 */
public record AppleKeyPair(AppleCertificateRole role, X509Certificate certificate, PrivateKey privateKey) {

    @Override
    public String toString() {
        return AppleKeyPair.class.getSimpleName() + "[" + role + "]";
    }
}
