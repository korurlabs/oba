package com.korur.oba.shrine.organization.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * One position one person holds in an organization, read without loading the membership or user entities. A person
 * with several positions has one row per position.
 */
public interface OrganizationMemberPositionProjection {

    UUID getUserId();

    OrganizationMemberPosition getPosition();
}
