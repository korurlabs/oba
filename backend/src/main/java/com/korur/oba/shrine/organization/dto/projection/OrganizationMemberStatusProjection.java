package com.korur.oba.shrine.organization.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * The {@link OrganizationMemberStatus} of one person in an organization, read without loading the membership or
 * user entities.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface OrganizationMemberStatusProjection {

    UUID getUserId();

    OrganizationMemberStatus getStatus();
}
