package com.korur.oba.connect.cloudflare.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * The caller of the posture API: Cloudflare, proven by an Access token signed for the Access application of
 * one organization's Cloudflare connection.
 *
 * Bigger picture:
 * The request body names no organization. The token's issuer and audience match exactly one connection, so the
 * organization whose Macs are scored is always the connection's, never one the caller chooses.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param connectionId   the matching Cloudflare connection, the only value of it that is logged
 * @param organizationId the organization of the matching Cloudflare connection
 * @param teamDomain     the Access team domain that issued the token, such as korur.cloudflareaccess.com
 * @param audTag         the AUD tag of the Access application the token was signed for
 */
public record CloudflarePosturePrincipal(UUID connectionId, UUID organizationId, String teamDomain, String audTag) {
}
