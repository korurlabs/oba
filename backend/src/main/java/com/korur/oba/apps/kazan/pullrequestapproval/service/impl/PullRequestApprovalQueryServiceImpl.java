package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalQueryRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalViewResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestApprovalRefusal;
import com.korur.oba.apps.kazan.pullrequestapproval.helper.AgentConfigPathMatcher;
import com.korur.oba.apps.kazan.pullrequestapproval.mapper.PullRequestApprovalMapper;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestPusherRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.validator.PullRequestApprovalValidator;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of pull request approval read operations.
 *
 * The view runs the checks of an approval in the same order and shows the
 * first refusal as its reason, so the view and the approval never disagree
 * about the same head. GitHub is read under no transaction, so no database
 * connection waits on it; each lookup in Kazan's own records runs in a
 * transaction of its own.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PullRequestApprovalQueryServiceImpl implements PullRequestApprovalQueryService {

    private final PullRequestApprovalRepository pullRequestApprovalRepository;
    private final PullRequestPusherRepository pullRequestPusherRepository;
    private final PullRequestApprovalValidator pullRequestApprovalValidator;
    private final PullRequestApprovalMapper pullRequestApprovalMapper;
    private final PullRequestRunLinkQueryService pullRequestRunLinkQueryService;
    private final AgentConfigPathMatcher agentConfigPathMatcher;
    private final AgentValidator agentValidator;
    private final GithubClient githubClient;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PullRequestApprovalViewResponse getApprovalView(User user, UUID organizationId,
                                                           PullRequestApprovalQueryRequest request) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_PULL_REQUEST_APPROVE);
        pullRequestApprovalValidator.ensureGithubEnabled(organizationId);
        String repositoryFullName = pullRequestApprovalValidator.ensureRepositoryListed(request.getRepository());
        PullRequestApprovalReview review = reviewPullRequest(organizationId, repositoryFullName,
                request.getNumber());

        String approverLogin = pullRequestApprovalValidator.findApproverLogin(organizationId, user.getId());
        Optional<PullRequestApprovalRefusal> refusal = pullRequestApprovalValidator.findRefusal(review,
                approverLogin, user.getId());
        return pullRequestApprovalMapper.toViewResponse(review, refusal.isEmpty(), refusal.orElse(null));
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PullRequestApprovalReview reviewPullRequest(UUID organizationId, String repositoryFullName, int number) {
        GithubPullRequestPayload pullRequest = pullRequestApprovalValidator.ensurePullRequestExists(
                repositoryFullName, number);
        GithubCommitListPayload commits = githubClient.listPullRequestCommits(repositoryFullName, number);
        GithubPullRequestFileListPayload files = githubClient.listPullRequestFiles(repositoryFullName, number);

        List<String> pusherLogins = pullRequestPusherRepository.findSenderLogins(organizationId, repositoryFullName,
                number);
        PullRequestRunLink runLink = pullRequestRunLinkQueryService.findRunLink(organizationId, repositoryFullName,
                number).orElse(null);
        PullRequestApproval approval = pullRequestApprovalRepository
                .findByOrganizationIdAndRepositoryFullNameAndNumberAndHeadSha(organizationId, repositoryFullName,
                        number, pullRequest.headSha())
                .orElse(null);

        return new PullRequestApprovalReview(repositoryFullName, pullRequest, commits, findCommitAuthorLogins(commits),
                pusherLogins, agentConfigPathMatcher.findAgentConfigPaths(files.files()), files.complete(), runLink,
                approval);
    }

    /**
     * Lists the GitHub logins that authored a commit, each once, in commit
     * order. A commit without a login adds nothing here; the approval refuses
     * it on its own.
     */
    private static List<String> findCommitAuthorLogins(GithubCommitListPayload commits) {
        Set<String> logins = new LinkedHashSet<>();
        for (GithubCommitPayload commit : commits.commits()) {
            if (commit.authorLogin() != null && !commit.authorLogin().isBlank()) {
                logins.add(commit.authorLogin());
            }
        }
        return new ArrayList<>(logins);
    }
}
