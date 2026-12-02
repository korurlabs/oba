package com.korur.oba.apps.kaya.agentwork.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * One GitHub Actions workflow run that failed on the head of an agent run's pull request. A list of them is
 * stored as JSON on the pull request when its CI verdict turns RED, so every CI fix run queued for that head
 * is served the same failures, however long after the verdict it starts.
 *
 * @param workflowName the workflow's name
 * @param url          the run on github.com
 */
public record AgentCiFailure(String workflowName, String url) {
}
