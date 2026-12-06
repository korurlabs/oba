package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The parts of a webhook delivery that the subscribed events carry, read from
 * https://docs.github.com/en/webhooks/webhook-events-and-payloads. Each event fills only its own parts;
 * the comment differs between events, so it is read on its own.
 *
 * @param action       what happened, for example "opened" or "completed"
 * @param installation the installation the delivery reports on
 * @param repository   the repository the activity happened in
 * @param sender       the account that caused the delivery
 * @param pullRequest  the pull request of pull_request, pull_request_review and pull_request_review_comment
 * @param review       the review of pull_request_review
 * @param issue        the issue or pull request of issue_comment
 * @param workflowRun  the run of workflow_run
 * @param before       the head commit before the push, on the synchronize action of pull_request
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiDelivery(
        @JsonProperty("action") String action,
        @JsonProperty("installation") GithubApiInstallation installation,
        @JsonProperty("repository") GithubApiRepository repository,
        @JsonProperty("sender") GithubApiUser sender,
        @JsonProperty("pull_request") GithubApiPullRequest pullRequest,
        @JsonProperty("review") GithubApiReview review,
        @JsonProperty("issue") GithubApiIssue issue,
        @JsonProperty("workflow_run") GithubApiWorkflowRun workflowRun,
        @JsonProperty("before") String before
) {
}
