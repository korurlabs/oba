package com.korur.oba.connect.apple.apns.dto;

// 3. Java SDK
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.UUID;

/**
 * Purpose:
 * The push certificate, its private key and its topic, as one Apple connection pushes with them.
 *
 * Bigger picture:
 * The connection id keys the TLS connection the client keeps for the certificate. toString names only the
 * connection, so a log of the record never prints the key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param connectionId the Apple connection the certificate belongs to
 * @param certificate  the push certificate Apple issued
 * @param privateKey   the private key of the push certificate
 * @param topic        the topic of the push certificate, which every push names
 */
public record ApnsCredentials(UUID connectionId, X509Certificate certificate, PrivateKey privateKey,
        String topic) {

    @Override
    public String toString() {
        return "ApnsCredentials[connectionId=" + connectionId + "]";
    }
}
