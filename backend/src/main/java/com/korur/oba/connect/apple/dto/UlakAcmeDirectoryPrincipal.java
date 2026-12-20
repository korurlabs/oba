package com.korur.oba.connect.apple.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The caller of an ACME directory or new-nonce request: anyone who names a known Apple connection. It
 * proves nothing about the caller; it only fixes the connection whose URLs and nonces are served.
 *
 * @param organizationId the organization of the connection
 * @param connectionId   the connection named by the path
 */
public record UlakAcmeDirectoryPrincipal(UUID organizationId, UUID connectionId) {
}
