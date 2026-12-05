package com.korur.oba.apps.kazan.pullrequestapproval.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;

/**
 * What an approval decision reads about one pull request: GitHub's facts at
 * the time of reading, the pushers Kazan recorded, the agent runs on it and
 * the approval of its head.
 *
 * @param repositoryFullName   the repository as the approval list spells it
 * @param pullRequest          the pull request, with its author and head commit
 * @param commits              the commits, oldest first, and whether GitHub listed them all
 * @param commitAuthorLogins   the GitHub logins that authored a commit, each once, in commit order
 * @param pusherLogins         the GitHub logins that opened or pushed to the pull request, sorted
 * @param warnings             the changed agent configuration paths, each once
 * @param changedFilesComplete false when GitHub listed only part of the changed files
 * @param runLink              the agent runs on it and their agents' owners, null when no run opened it
 * @param approval             the approval of the head commit, null when the head is not approved
 */
public record PullRequestApprovalReview(
        String repositoryFullName,
        GithubPullRequestPayload pullRequest,
        GithubCommitListPayload commits,
        List<String> commitAuthorLogins,
        List<String> pusherLogins,
        List<String> warnings,
        boolean changedFilesComplete,
        PullRequestRunLink runLink,
        PullRequestApproval approval
) {
}
