package com.korur.oba.connect.apple.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.security.cert.X509Certificate;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * The Apple connection a device path names, as the device chains need it: which organization it serves,
 * whether a new Mac may enroll through it, and what a Mac's signed message is checked against.
 *
 * Bigger picture:
 * The connection is the only source of the organization of a device request, and its device CA is the
 * only trust anchor of the Mac's identity certificate, so a certificate of another connection never
 * reaches a device row. It carries no private key and no token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @param id                  the connection id from the path
 * @param organizationId      the organization of the connection, the only source of a Mac's organization
 * @param enrollmentOpen      true when the connection holds an unexpired Apple Business token and push
 *                            certificate, which a new enrollment needs and an enrolled Mac does not
 * @param deviceCaCertificate the CA that issued every identity of the connection's Macs
 * @param apnsTopic           the push topic Authenticate and TokenUpdate must name, null before a push
 *                            certificate is uploaded
 */
public record AppleDeviceConnection(UUID id, UUID organizationId, boolean enrollmentOpen,
        X509Certificate deviceCaCertificate, String apnsTopic) {
}
