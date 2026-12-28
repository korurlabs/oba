package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * One active rule of a branch, as GitHub answers GET /repos/{owner}/{repo}/rules/branches/{branch}
 * (https://docs.github.com/en/rest/repos/rules#get-rules-for-a-branch).
 *
 * Bigger picture:
 * GitHub gives every type of rule its own parameters. Only those of the required status checks and of the pull
 * request rule are read, so in a rule of another type each of them is null.
 *
 * Like every record in this package, it carries the GithubApi prefix because it mirrors GitHub's own JSON, with
 * GitHub's field names, and it never leaves the connector.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 * @param type       the rule's type, such as "required_status_checks", "pull_request" or "merge_queue"
 * @param parameters the rule's settings; null for a rule that has none
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiBranchRule(
        @JsonProperty("type") String type,
        @JsonProperty("parameters") Parameters parameters
) {

    /**
     * Purpose:
     * The settings of a rule.
     *
     * Bigger picture:
     * The first two belong to a rule of type "required_status_checks", the other three to one of type
     * "pull_request". Each is null when GitHub did not give it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param strictRequiredStatusChecksPolicy whether a pull request must be up to date with the branch
     * @param requiredStatusChecks             the checks that must pass
     * @param requiredApprovingReviewCount     how many approvals a pull request needs
     * @param dismissStaleReviewsOnPush        whether a push takes away the approvals given before it
     * @param requireLastPushApproval          whether someone other than the last pusher must approve that push
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Parameters(
            @JsonProperty("strict_required_status_checks_policy") Boolean strictRequiredStatusChecksPolicy,
            @JsonProperty("required_status_checks") List<RequiredStatusCheck> requiredStatusChecks,
            @JsonProperty("required_approving_review_count") Integer requiredApprovingReviewCount,
            @JsonProperty("dismiss_stale_reviews_on_push") Boolean dismissStaleReviewsOnPush,
            @JsonProperty("require_last_push_approval") Boolean requireLastPushApproval
    ) {
    }

    /**
     * Purpose:
     * One check that must pass before a pull request merges.
     *
     * Bigger picture:
     * The checks are only counted: a rule can be there without naming any.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param context the check's name
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RequiredStatusCheck(
            @JsonProperty("context") String context
    ) {
    }
}
