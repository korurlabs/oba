package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The text a config change review fire carries to the reviewer agent's routine, serialised as JSON. The session
 * treats it as untrusted data: it reads the change through the agent change review endpoint, which serves it only to
 * the configured reviewer agent, only for a version of its own organization that waits for a review, and only when
 * the agent may decide that change.
 *
 * @param v         the format version
 * @param kind      always CHANGE_REVIEW, which tells this fire from a plan or a pull request review
 * @param versionId the version to review
 * @param packId    the pack the version changes
 * @param pack      the pack's name, for the session's own log
 * @param number    the version's number within its pack
 */
public record AgentChangeReviewFireText(int v, String kind, UUID versionId, UUID packId, String pack, int number) {
}
