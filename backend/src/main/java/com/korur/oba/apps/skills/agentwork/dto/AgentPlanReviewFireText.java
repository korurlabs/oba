package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The text a plan review fire carries to the reviewer agent's routine, serialised as JSON. The session treats it as
 * untrusted data: it reads the plan through the plan review endpoint, which serves it only to the configured
 * reviewer agent and only for an agent's plan of its own organization.
 *
 * @param v         the format version
 * @param kind      always PLAN_REVIEW, which tells this fire from a pull request review
 * @param planId    the plan
 * @param versionId the version to review
 * @param ticket    the key of the ticket the plan was written for
 */
public record AgentPlanReviewFireText(int v, String kind, UUID planId, UUID versionId, String ticket) {
}
