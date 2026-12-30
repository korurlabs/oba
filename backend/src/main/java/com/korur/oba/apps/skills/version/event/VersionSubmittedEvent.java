package com.korur.oba.apps.skills.version.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published inside the transaction that put a version IN_REVIEW, by a person's submit or by a proposal, so the
 * reviewer agent is asked for its verdict once the version has committed and never for a version that rolled back,
 * such as a submit whose compositions the release check refused.
 *
 * @param organizationId the organization of the version
 * @param versionId      the version now waiting for a review
 */
public record VersionSubmittedEvent(UUID organizationId, UUID versionId) {
}
