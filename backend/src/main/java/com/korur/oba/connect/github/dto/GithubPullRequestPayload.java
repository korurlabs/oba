package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.enums.GithubPullRequestState;

/**
 * One pull request with its branches, read when a member selects it and again when the share is
 * sent, so the shared facts always come from GitHub.
 *
 * It is the connector's own view of a pull request, built from GitHub's
 * {@link com.korur.oba.connect.github.dto.api.GithubApiPullRequest} by
 * {@link com.korur.oba.connect.github.mapper.GithubPayloadMapper}. The rest of oba reads this record, never
 * GitHub's, so GitHub's JSON shape stays inside the connector. It is no request or response of an oba endpoint,
 * so the DTO naming convention's names do not fit it; like the connector's other records that it hands to the
 * rest of oba, it ends in Payload.
 *
 * @param number         the pull request number within its repository
 * @param title          the title as GitHub holds it, not shortened
 * @param state          the state, with draft and merged told apart
 * @param authorLogin    the login of the account that opened it
 * @param authorAssociation how that account relates to the repository, as GitHub names it, such as
 *                       "MEMBER", "CONTRIBUTOR" or "NONE"; null when GitHub left it out
 * @param updatedAt      when it last changed
 * @param url            "https://github.com/{fullName}/pull/{number}", built, never taken from GitHub
 * @param headRef        the branch with the changes
 * @param baseRef        the branch it merges into
 * @param headSha        the commit the head branch points at, which an approval is bound to
 * @param headRepository the "owner/name" of the repository the head branch is in, which differs from the
 *                       pull request's own repository for a pull request from a fork; null when GitHub no
 *                       longer has that repository, as for a deleted fork
 * @param mergeable      whether GitHub can merge the head into the base without conflicts; null when it
 *                       did not say, which it does while it still computes the answer after a push
 * @param defaultBranch  the default branch of the pull request's own repository, read from its base
 *                       repository; a merge counts as shipped only into this branch, the one the
 *                       repository's review rules protect; null when GitHub left it out
 * @param nodeId         GitHub's global node ID of the pull request, which its GraphQL API takes as the pull
 *                       request's ID, for example to turn on auto-merge; null when GitHub left it out
 * @param additions      the lines the pull request adds, as GitHub counts them over every file and whitespace
 *                       included; null when GitHub left it out, as its list of pull requests does
 * @param deletions      the lines the pull request deletes, counted the same way; null when GitHub left it out
 * @param labels         the labels on the pull request, empty when it has none; null when GitHub left them out
 */
public record GithubPullRequestPayload(
        int number,
        String title,
        GithubPullRequestState state,
        String authorLogin,
        String authorAssociation,
        Instant updatedAt,
        String url,
        String headRef,
        String baseRef,
        String headSha,
        String headRepository,
        Boolean mergeable,
        String defaultBranch,
        String nodeId,
        Integer additions,
        Integer deletions,
        List<GithubLabelPayload> labels
) {
}
