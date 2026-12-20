package com.korur.oba.connect.apple.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.security.cert.X509Certificate;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * What a Mac's signed message is checked against: the Apple connection named in its path.
 *
 * Bigger picture:
 * The connection is the only source of the organization of a device request, and its device CA is the
 * only trust anchor of the Mac's identity certificate, so a certificate of another connection never
 * reaches a device row. It carries no private key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param id                  the connection ID
 * @param organizationId      the organization the connection belongs to
 * @param deviceCaCertificate the CA that issued every identity of the connection's Macs
 * @param apnsTopic           the push topic Authenticate and TokenUpdate must name, null before a push
 *                            certificate is uploaded
 */
public record AppleMdmConnection(UUID id, UUID organizationId, X509Certificate deviceCaCertificate,
        String apnsTopic) {
}
