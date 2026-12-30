package com.korur.oba.apps.skills.agentwork.dto.internal;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;

/**
 * One entry of the review list, as {@link AgentReviewProperties#findListedRepository} finds it: a whole repository,
 * or one folder of it.
 *
 * @param fullName the repository as "owner/name", spelled as in the list
 * @param folder   the folder the entry is limited to, without a trailing slash; null for the whole repository
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public record AgentReviewRepositoryInternal(String fullName, String folder) {
}
