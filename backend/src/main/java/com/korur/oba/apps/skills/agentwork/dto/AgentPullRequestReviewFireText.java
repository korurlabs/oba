package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The text a fire of the reviewer agent's routine carries to ask for the review of a pull request, serialised as
 * JSON. The session treats it as untrusted data: it reads the pull request from GitHub itself, and its review is
 * posted only through {@link com.korur.oba.apps.skills.agentwork.service.AgentReviewService#post}, which checks the
 * repository, the author and the head again.
 *
 * @param v          the format version
 * @param kind       always "PR_REVIEW", so the routine tells it from its other kinds of work
 * @param repository the repository as "owner/name"
 * @param number     the pull request number
 * @param headSha    the head commit the delivery reported, the one to review
 */
public record AgentPullRequestReviewFireText(int v, String kind, String repository, int number, String headSha) {
}
