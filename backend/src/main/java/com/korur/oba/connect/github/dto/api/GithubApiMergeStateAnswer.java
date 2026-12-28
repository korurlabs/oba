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
 * Holds GitHub's answer to {@link com.korur.oba.connect.github.constant.GithubConstant#MERGE_STATE_QUERY}.
 *
 * Bigger picture:
 * Every part can be null, so a part GitHub left out is told apart from a real value and refused. The nested records
 * hold exactly the fields the query selects.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 * @param data   the pull request's head, merge state and review threads; null when GitHub refused the query
 * @param errors what GitHub refused; null when it refused nothing
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiMergeStateAnswer(@JsonProperty("data") Data data,
                                        @JsonProperty("errors") List<GithubApiGraphqlError> errors) {
    public record Data(@JsonProperty("node") PullRequest node) {}
    // The review decision is null when no review is required, the auto-merge when it is off.
    public record PullRequest(@JsonProperty("headRefOid") String headRefOid,
                              @JsonProperty("reviewDecision") String reviewDecision,
                              @JsonProperty("mergeStateStatus") String mergeStateStatus,
                              @JsonProperty("isInMergeQueue") Boolean isInMergeQueue,
                              @JsonProperty("autoMergeRequest") AutoMergeRequest autoMergeRequest,
                              @JsonProperty("reviewThreads") ReviewThreads reviewThreads) {}
    public record AutoMergeRequest(@JsonProperty("enabledAt") String enabledAt) {}
    public record ReviewThreads(@JsonProperty("pageInfo") PageInfo pageInfo,
                                @JsonProperty("nodes") List<ReviewThread> nodes) {}
    public record PageInfo(@JsonProperty("hasNextPage") Boolean hasNextPage) {}
    public record ReviewThread(@JsonProperty("isResolved") Boolean isResolved,
                               @JsonProperty("comments") Comments comments) {}
    public record Comments(@JsonProperty("nodes") List<Comment> nodes) {}
    // The author is null when the account was deleted.
    public record Comment(@JsonProperty("author") Author author) {}
    public record Author(@JsonProperty("__typename") String type, @JsonProperty("login") String login) {}
}
