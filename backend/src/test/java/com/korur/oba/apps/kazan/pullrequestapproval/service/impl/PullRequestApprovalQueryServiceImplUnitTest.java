package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import com.korur.oba.apps.kazan.pullrequestapproval.mapper.PullRequestApprovalMapperImpl;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestPusherRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.validator.PullRequestApprovalValidator;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class PullRequestApprovalQueryServiceImplUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final int NUMBER = PullRequestApprovalMocks.NUMBER;

    @Mock
    private PullRequestApprovalRepository pullRequestApprovalRepository;
    @Mock
    private PullRequestPusherRepository pullRequestPusherRepository;
    @Mock
    private PullRequestApprovalValidator pullRequestApprovalValidator;
    @Mock
    private PullRequestRunLinkQueryService pullRequestRunLinkQueryService;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private GithubClient githubClient;

    private final UUID organizationId = UUID.randomUUID();
    private User reader;
    private PullRequestApprovalQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        reader = PullRequestApprovalMocks.user("Ada", "Lovelace");
        service = new PullRequestApprovalQueryServiceImpl(pullRequestApprovalRepository, pullRequestPusherRepository,
                pullRequestApprovalValidator, new PullRequestApprovalMapperImpl(), pullRequestRunLinkQueryService,
                new AgentConfigPathMatcher(), agentValidator, githubClient);
    }

    private void githubHas(GithubPullRequestPayload pullRequest, GithubCommitListPayload commits,
                           GithubPullRequestFileListPayload files) {
        when(pullRequestApprovalValidator.ensurePullRequestExists(REPOSITORY, NUMBER)).thenReturn(pullRequest);
        when(githubClient.listPullRequestCommits(REPOSITORY, NUMBER)).thenReturn(commits);
        when(githubClient.listPullRequestFiles(REPOSITORY, NUMBER)).thenReturn(files);
    }

    private static GithubPullRequestFileListPayload files(boolean complete, String... paths) {
        List<GithubPullRequestFilePayload> files = new ArrayList<>();
        for (String path : paths) {
            files.add(new GithubPullRequestFilePayload(path, null, "modified", null));
        }
        return new GithubPullRequestFileListPayload(files, complete);
    }

    private static PullRequestApprovalQueryRequest query() {
        PullRequestApprovalQueryRequest request = new PullRequestApprovalQueryRequest();
        request.setRepository(REPOSITORY);
        request.setNumber(NUMBER);
        return request;
    }

    @Nested
    class ReviewPullRequest {

        @Test
        void pullRequestWithPushersAndWarnings_collectsEverythingTheApprovalChecks() {
            // Arrange
            GithubCommitListPayload commits = new GithubCommitListPayload(List.of(
                    new GithubCommitPayload("a".repeat(40), PullRequestApprovalMocks.COMMIT_LOGIN, "one"),
                    new GithubCommitPayload("b".repeat(40), null, "two"),
                    new GithubCommitPayload("c".repeat(40), PullRequestApprovalMocks.COMMIT_LOGIN, "three")), true);
            githubHas(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                    PullRequestApprovalMocks.HEAD_SHA), commits, files(false, "src/App.java", "AGENTS.md"));
            when(pullRequestPusherRepository.findSenderLogins(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of(PullRequestApprovalMocks.PUSHER_LOGIN));
            PullRequestRunLink runLink = new PullRequestRunLink(UUID.randomUUID(), "KAZ-7",
                    Set.of(UUID.randomUUID(), UUID.randomUUID()));
            when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(runLink));
            when(pullRequestApprovalRepository.findByOrganizationIdAndRepositoryFullNameAndNumberAndHeadSha(
                    organizationId, REPOSITORY, NUMBER, PullRequestApprovalMocks.HEAD_SHA)).thenReturn(Optional.empty());

            // Act
            PullRequestApprovalReview review = service.reviewPullRequest(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(review.repositoryFullName()).isEqualTo(REPOSITORY);
            assertThat(review.commitAuthorLogins()).containsExactly(PullRequestApprovalMocks.COMMIT_LOGIN);
            assertThat(review.pusherLogins()).containsExactly(PullRequestApprovalMocks.PUSHER_LOGIN);
            assertThat(review.warnings()).containsExactly("AGENTS.md");
            assertThat(review.changedFilesComplete()).isFalse();
            assertThat(review.runLink()).isEqualTo(runLink);
            assertThat(review.approval()).isNull();
        }

        @Test
        void headApprovedBeforeAPush_looksUpTheNewHeadOnlyAndFindsNoApproval() {
            // Arrange
            githubHas(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                            PullRequestApprovalMocks.OTHER_HEAD_SHA),
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN), files(true));
            when(pullRequestPusherRepository.findSenderLogins(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of());
            when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());
            when(pullRequestApprovalRepository.findByOrganizationIdAndRepositoryFullNameAndNumberAndHeadSha(
                    organizationId, REPOSITORY, NUMBER, PullRequestApprovalMocks.OTHER_HEAD_SHA))
                    .thenReturn(Optional.empty());

            // Act
            PullRequestApprovalReview review = service.reviewPullRequest(organizationId, REPOSITORY, NUMBER);

            // Assert
            assertThat(review.pullRequest().headSha()).isEqualTo(PullRequestApprovalMocks.OTHER_HEAD_SHA);
            assertThat(review.approval()).isNull();
            assertThat(review.runLink()).isNull();
        }
    }

    @Nested
    class GetApprovalView {

        private void reviewable(PullRequestApproval approval) {
            githubHas(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                    PullRequestApprovalMocks.HEAD_SHA), PullRequestApprovalMocks.commits(
                    PullRequestApprovalMocks.COMMIT_LOGIN), files(true));
            when(pullRequestApprovalValidator.ensureRepositoryListed(REPOSITORY)).thenReturn(REPOSITORY);
            when(pullRequestPusherRepository.findSenderLogins(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(List.of());
            when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());
            when(pullRequestApprovalRepository.findByOrganizationIdAndRepositoryFullNameAndNumberAndHeadSha(
                    organizationId, REPOSITORY, NUMBER, PullRequestApprovalMocks.HEAD_SHA))
                    .thenReturn(Optional.ofNullable(approval));
            when(pullRequestApprovalValidator.findApproverLogin(organizationId, reader.getId()))
                    .thenReturn(PullRequestApprovalMocks.APPROVER_LOGIN);
        }

        @Test
        void approvableHead_returnsCanApproveWithoutReason() {
            // Arrange
            reviewable(null);
            when(pullRequestApprovalValidator.findRefusal(any(PullRequestApprovalReview.class),
                    any(String.class), any(UUID.class))).thenReturn(Optional.empty());

            // Act
            PullRequestApprovalViewResponse view = service.getApprovalView(reader, organizationId, query());

            // Assert
            assertThat(view.canApprove()).isTrue();
            assertThat(view.reason()).isNull();
            assertThat(view.headSha()).isEqualTo(PullRequestApprovalMocks.HEAD_SHA);
            assertThat(view.authorLogin()).isEqualTo(PullRequestApprovalMocks.AUTHOR_LOGIN);
            assertThat(view.approval()).isNull();
        }

        @Test
        void approvedHead_returnsTheApprovalAndTheRefusalReason() {
            // Arrange
            PullRequestApproval approval = PullRequestApprovalMocks.approval(organizationId,
                    PullRequestApprovalMocks.user("Grace", "Hopper"));
            reviewable(approval);
            when(pullRequestApprovalValidator.findRefusal(any(PullRequestApprovalReview.class),
                    any(String.class), any(UUID.class)))
                    .thenReturn(Optional.of(PullRequestApprovalRefusal.ALREADY_APPROVED));

            // Act
            PullRequestApprovalViewResponse view = service.getApprovalView(reader, organizationId, query());

            // Assert
            assertThat(view.canApprove()).isFalse();
            assertThat(view.reason()).isEqualTo(PullRequestApprovalRefusal.ALREADY_APPROVED);
            assertThat(view.approval().id()).isEqualTo(approval.getId());
            assertThat(view.approval().checkRunId()).isEqualTo(approval.getCheckRunId());
        }

        @Test
        void agentCaller_throwsForbiddenBeforeReadingGithub() {
            // Arrange
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_PULL_REQUEST_APPROVE));
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(reader, AgentConstant.ACTION_PULL_REQUEST_APPROVE);

            // Act
            Throwable thrown = catchThrowable(() -> service.getApprovalView(reader, organizationId, query()));

            // Assert
            assertThat(thrown).isSameAs(refusal);
            verifyNoInteractions(githubClient, pullRequestApprovalValidator, pullRequestApprovalRepository);
        }
    }
}
