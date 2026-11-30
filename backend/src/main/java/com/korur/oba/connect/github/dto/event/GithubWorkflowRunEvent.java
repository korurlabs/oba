package com.korur.oba.connect.github.dto.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;

/**
 * A GitHub Actions workflow run was requested, started or completed (workflow_run).
 *
 * @param context     the delivery
 * @param workflowRun the run
 */
public record GithubWorkflowRunEvent(
        GithubDeliveryContext context,
        GithubWorkflowRunPayload workflowRun
) {
}
