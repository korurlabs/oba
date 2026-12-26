package com.korur.oba.shrine.organization.event;

// 3. Java SDK
import java.util.UUID;

/**
 * Published in the transaction that gives a member another role, for what is open only from a certain role up. The
 * membership itself goes on; {@link AccessRevokedEvent} tells when it ends.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param userId         the member
 * @param organizationId the organization
 */
public record MemberRoleChangedEvent(UUID userId, UUID organizationId) {
}
