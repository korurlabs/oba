package com.korur.oba.shrine.organization.event;

// 3. Java SDK
import java.util.UUID;

/**
 * Published when organization access starts for a member, or for every member of an organization: a member joined,
 * was restored or enabled; an organization was enabled again. It is the counterpart of {@link AccessRevokedEvent}.
 *
 * It is published in the transaction of the change, before a restored membership has all its fields, so a consumer
 * reads the member's state only after the commit.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param userId         the user who gained access, or null for every member of the organization
 * @param organizationId the organization
 */
public record AccessGrantedEvent(UUID userId, UUID organizationId) {

    /**
     * One membership started.
     *
     * @param userId         the member
     * @param organizationId the organization
     * @return the event for that one pair
     */
    public static AccessGrantedEvent member(UUID userId, UUID organizationId) {
        return new AccessGrantedEvent(userId, organizationId);
    }

    /**
     * An organization was enabled again, which gives every active member access.
     *
     * @param organizationId the organization
     * @return the event for every member of the organization
     */
    public static AccessGrantedEvent organization(UUID organizationId) {
        return new AccessGrantedEvent(null, organizationId);
    }
}
