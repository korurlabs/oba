package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.apps.kazan.pullrequestapproval.mapper.PullRequestApprovalMapperImpl;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.validator.PullRequestApprovalValidator;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.dojo.exception.enums.ExceptionStateError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class PullRequestApprovalServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-30T09:00:00Z");
    private static final long CHECK_RUN_ID = 4012345678L;

    @Mock
    private PullRequestApprovalRepository pullRequestApprovalRepository;
    @Mock
    private PullRequestApprovalQueryService pullRequestApprovalQueryService;
    @Mock
    private PullRequestApprovalValidator pullRequestApprovalValidator;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private PlatformTransactionManager transactionManager;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID approvalId = UUID.randomUUID();
    private final PullRequestApprovalRequest request = new PullRequestApprovalRequest(
            PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
            PullRequestApprovalMocks.HEAD_SHA);

    private User approver;
    private PullRequestApprovalReview review;
    private PullRequestApprovalServiceImpl service;

    @BeforeEach
    void setUp() {
        approver = PullRequestApprovalMocks.user("Ada", "Lovelace");
        review = PullRequestApprovalMocks.review();
        service = new PullRequestApprovalServiceImpl(pullRequestApprovalRepository, pullRequestApprovalQueryService,
                pullRequestApprovalValidator, new PullRequestApprovalMapperImpl(), agentValidator,
                githubApprovalsClient, Clock.fixed(NOW, ZoneOffset.UTC), new TransactionTemplate(transactionManager),
                new LoggingService());
    }

    private void passChecksUpToTheReview() {
        when(pullRequestApprovalValidator.ensureApproverLogin(organizationId, approver.getId()))
                .thenReturn(PullRequestApprovalMocks.APPROVER_LOGIN);
        when(pullRequestApprovalValidator.ensureRepositoryListed(PullRequestApprovalMocks.REPOSITORY_FULL_NAME))
                .thenReturn(PullRequestApprovalMocks.REPOSITORY_FULL_NAME);
        when(pullRequestApprovalQueryService.reviewPullRequest(organizationId,
                PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER)).thenReturn(review);
    }

    /**
     * Stores like the database: the first save gives the row its ID, the later ones keep it.
     */
    private void storeWithId() {
        when(pullRequestApprovalRepository.saveAndFlush(any(PullRequestApproval.class)))
                .thenAnswer((InvocationOnMock invocation) -> {
                    PullRequestApproval approval = invocation.getArgument(0);
                    if (approval.getId() == null) {
                        approval.setId(approvalId);
                    }
                    return approval;
                });
    }

    @Nested
    class Approve {

        @Test
        void approvableHead_storesApprovalPostsCheckOnTheHeadAndStoresItsId() {
            // Arrange
            passChecksUpToTheReview();
            storeWithId();
            when(githubApprovalsClient.createApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, approvalId.toString())).thenReturn(CHECK_RUN_ID);

            // Act
            PullRequestApprovalResponse response = service.approve(approver, organizationId, request);

            // Assert
            assertThat(response.id()).isEqualTo(approvalId);
            assertThat(response.headSha()).isEqualTo(PullRequestApprovalMocks.HEAD_SHA);
            assertThat(response.checkRunId()).isEqualTo(CHECK_RUN_ID);
            assertThat(response.approvedAt()).isEqualTo(NOW);
            assertThat(response.approvedById()).isEqualTo(approver.getId());
            ArgumentCaptor<PullRequestApproval> stored = ArgumentCaptor.forClass(PullRequestApproval.class);
            verify(pullRequestApprovalRepository, times(2)).saveAndFlush(stored.capture());
            PullRequestApproval approval = stored.getValue();
            assertThat(approval.getOrganizationId()).isEqualTo(organizationId);
            assertThat(approval.getRepositoryFullName()).isEqualTo(PullRequestApprovalMocks.REPOSITORY_FULL_NAME);
            assertThat(approval.getNumber()).isEqualTo(PullRequestApprovalMocks.NUMBER);
            assertThat(approval.getApprovedBy()).isSameAs(approver);
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
        }

        @Test
        void approvableHead_runsEveryCheckBeforeTheFirstWriteInOrder() {
            // Arrange
            passChecksUpToTheReview();
            storeWithId();
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenReturn(CHECK_RUN_ID);

            // Act
            service.approve(approver, organizationId, request);

            // Assert
            InOrder order = inOrder(agentValidator, pullRequestApprovalValidator, pullRequestApprovalQueryService,
                    pullRequestApprovalRepository, githubApprovalsClient);
            order.verify(agentValidator).ensureCallerIsNotAgent(approver, AgentConstant.ACTION_PULL_REQUEST_APPROVE);
            order.verify(pullRequestApprovalValidator).ensureGithubEnabled(organizationId);
            order.verify(pullRequestApprovalValidator).ensureApproverLogin(organizationId, approver.getId());
            order.verify(pullRequestApprovalValidator).ensureRepositoryListed(request.repository());
            order.verify(pullRequestApprovalValidator).ensureApprovalsAppConfigured(
                    PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER);
            order.verify(pullRequestApprovalQueryService).reviewPullRequest(organizationId,
                    PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER);
            order.verify(pullRequestApprovalValidator).ensureHeadCurrent(review, PullRequestApprovalMocks.HEAD_SHA);
            order.verify(pullRequestApprovalValidator).ensureApprovable(review,
                    PullRequestApprovalMocks.APPROVER_LOGIN, approver.getId());
            order.verify(pullRequestApprovalRepository).saveAndFlush(any(PullRequestApproval.class));
            order.verify(githubApprovalsClient).createApprovalCheckRun(anyString(), anyString(), anyString());
            order.verify(pullRequestApprovalRepository).saveAndFlush(any(PullRequestApproval.class));
        }

        @Test
        void agentCaller_throwsForbiddenBeforeReadingOrWritingAnything() {
            // Arrange
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_PULL_REQUEST_APPROVE));
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(approver, AgentConstant.ACTION_PULL_REQUEST_APPROVE);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(refusal);
            verifyNoInteractions(pullRequestApprovalValidator, pullRequestApprovalQueryService,
                    pullRequestApprovalRepository, githubApprovalsClient);
        }

        @Test
        void approvalsAppNotConfigured_readsNoPullRequestAndStoresNothing() {
            // Arrange
            when(pullRequestApprovalValidator.ensureApproverLogin(organizationId, approver.getId()))
                    .thenReturn(PullRequestApprovalMocks.APPROVER_LOGIN);
            when(pullRequestApprovalValidator.ensureRepositoryListed(PullRequestApprovalMocks.REPOSITORY_FULL_NAME))
                    .thenReturn(PullRequestApprovalMocks.REPOSITORY_FULL_NAME);
            doThrow(new InternalServerErrorException(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED))
                    .when(pullRequestApprovalValidator).ensureApprovalsAppConfigured(
                            PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isInstanceOf(InternalServerErrorException.class);
            verifyNoInteractions(pullRequestApprovalQueryService, pullRequestApprovalRepository,
                    githubApprovalsClient);
        }

        @Test
        void headMoved_storesNothingAndPostsNoCheck() {
            // Arrange
            passChecksUpToTheReview();
            doThrow(new ConflictException(ExceptionStateError.CONFLICT, Map.of()))
                    .when(pullRequestApprovalValidator).ensureHeadCurrent(review, PullRequestApprovalMocks.HEAD_SHA);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isInstanceOf(ConflictException.class);
            verifyNoInteractions(pullRequestApprovalRepository, githubApprovalsClient);
        }

        @Test
        void refusedApprover_storesNothingAndPostsNoCheck() {
            // Arrange
            passChecksUpToTheReview();
            doThrow(new ForbiddenException(ExceptionDomainKazanError.SEC_PULL_REQUEST_APPROVAL_REFUSED, Map.of()))
                    .when(pullRequestApprovalValidator).ensureApprovable(review,
                            PullRequestApprovalMocks.APPROVER_LOGIN, approver.getId());

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(pullRequestApprovalRepository, githubApprovalsClient);
        }

        @Test
        void parallelApprovalStoredFirst_throwsConflictAndPostsNoCheck() {
            // Arrange
            passChecksUpToTheReview();
            DataIntegrityViolationException violation = new DataIntegrityViolationException("duplicate");
            when(pullRequestApprovalRepository.saveAndFlush(any(PullRequestApproval.class))).thenThrow(violation);
            ConflictException duplicate = new ConflictException(ExceptionStateError.DUPLICATE_ENTITY,
                    Map.of(PullRequestApprovalConstant.FIELD_HEAD_SHA, PullRequestApprovalMocks.HEAD_SHA));
            doThrow(duplicate).when(pullRequestApprovalValidator).ensureNoParallelApproval(violation,
                    organizationId, PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
                    PullRequestApprovalMocks.HEAD_SHA);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(duplicate);
            verifyNoInteractions(githubApprovalsClient);
        }

        @Test
        void otherIntegrityFailure_passesItOnAndPostsNoCheck() {
            // Arrange
            passChecksUpToTheReview();
            DataIntegrityViolationException violation = new DataIntegrityViolationException("other");
            when(pullRequestApprovalRepository.saveAndFlush(any(PullRequestApproval.class))).thenThrow(violation);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(violation);
            verifyNoInteractions(githubApprovalsClient);
        }

        @Test
        void checkRunRefused_removesTheApprovalAndPassesTheFailureOn() {
            // Arrange
            passChecksUpToTheReview();
            storeWithId();
            BadGatewayException failure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenThrow(failure);
            when(pullRequestApprovalRepository.deletePendingById(approvalId)).thenReturn(1);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(failure);
            verify(pullRequestApprovalRepository).deletePendingById(approvalId);
            verify(pullRequestApprovalRepository, never()).findById(any());
            verify(pullRequestApprovalRepository, times(1)).saveAndFlush(any(PullRequestApproval.class));
            verify(githubApprovalsClient, never()).findApprovalCheckRun(anyString(), anyString(), anyString());
        }

        @Test
        void checkRunRefusedAfterAnotherApproverCompletedTheApproval_answersTheApprovalWithTheirCheck() {
            // Arrange
            passChecksUpToTheReview();
            storeWithId();
            BadGatewayException failure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenThrow(failure);
            when(pullRequestApprovalRepository.deletePendingById(approvalId)).thenReturn(0);
            long otherCheckRunId = CHECK_RUN_ID + 1;
            PullRequestApproval completed = PullRequestApprovalMocks.approval(organizationId, approver);
            completed.setId(approvalId);
            completed.setCheckRunId(otherCheckRunId);
            when(pullRequestApprovalRepository.findById(approvalId)).thenReturn(Optional.of(completed));

            // Act
            PullRequestApprovalResponse response = service.approve(approver, organizationId, request);

            // Assert
            assertThat(response.id()).isEqualTo(approvalId);
            assertThat(response.checkRunId()).isEqualTo(otherCheckRunId);
            assertThat(response.approvedById()).isEqualTo(approver.getId());
            ArgumentCaptor<PullRequestApproval> stored = ArgumentCaptor.forClass(PullRequestApproval.class);
            verify(pullRequestApprovalRepository, times(2)).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getCheckRunId()).isEqualTo(otherCheckRunId);
            verify(githubApprovalsClient, never()).findApprovalCheckRun(anyString(), anyString(), anyString());
        }

        @Test
        void checkRunRefusedAndTheApprovalIsGone_passesTheFailureOn() {
            // Arrange
            passChecksUpToTheReview();
            storeWithId();
            BadGatewayException failure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenThrow(failure);
            when(pullRequestApprovalRepository.deletePendingById(approvalId)).thenReturn(0);
            when(pullRequestApprovalRepository.findById(approvalId)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(failure);
            verify(pullRequestApprovalRepository, times(1)).saveAndFlush(any(PullRequestApproval.class));
        }

        @Test
        void checkRunRefusedAndRemovalFails_passesTheCheckFailureOnWithTheRemovalFailureAttached() {
            // Arrange
            passChecksUpToTheReview();
            storeWithId();
            BadGatewayException failure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenThrow(failure);
            IllegalStateException removalFailure = new IllegalStateException("database gone");
            when(pullRequestApprovalRepository.deletePendingById(approvalId)).thenThrow(removalFailure);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(failure);
            assertThat(List.of(thrown.getSuppressed())).containsExactly(removalFailure);
        }
    }

    @Nested
    class UnclearCheckRunAnswer {

        private final GithubOutcomeUnknownException failure = new GithubOutcomeUnknownException();

        @BeforeEach
        void postTimesOut() {
            passChecksUpToTheReview();
            storeWithId();
            when(githubApprovalsClient.createApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, approvalId.toString())).thenThrow(failure);
        }

        @Test
        void checkFoundByTheApprovalId_storesItsIdAndKeepsTheApproval() {
            // Arrange
            when(githubApprovalsClient.findApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, approvalId.toString())).thenReturn(Optional.of(CHECK_RUN_ID));

            // Act
            PullRequestApprovalResponse response = service.approve(approver, organizationId, request);

            // Assert
            assertThat(response.id()).isEqualTo(approvalId);
            assertThat(response.checkRunId()).isEqualTo(CHECK_RUN_ID);
            ArgumentCaptor<PullRequestApproval> stored = ArgumentCaptor.forClass(PullRequestApproval.class);
            verify(pullRequestApprovalRepository, times(2)).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getCheckRunId()).isEqualTo(CHECK_RUN_ID);
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
        }

        @Test
        void noCheckFound_keepsTheApprovalPendingAndPassesTheFailureOn() {
            // Arrange
            when(githubApprovalsClient.findApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, approvalId.toString())).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(failure);
            ArgumentCaptor<PullRequestApproval> stored = ArgumentCaptor.forClass(PullRequestApproval.class);
            verify(pullRequestApprovalRepository, times(1)).saveAndFlush(stored.capture());
            assertThat(stored.getValue().getCheckRunId()).isNull();
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
        }

        @Test
        void lookupFails_keepsTheApprovalPendingAndPassesTheFailureOnWithTheLookupFailureAttached() {
            // Arrange
            BadGatewayException lookupFailure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubApprovalsClient.findApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, approvalId.toString())).thenThrow(lookupFailure);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(failure);
            assertThat(List.of(thrown.getSuppressed())).containsExactly(lookupFailure);
            verify(pullRequestApprovalRepository, times(1)).saveAndFlush(any(PullRequestApproval.class));
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
        }
    }

    @Nested
    class PendingApproval {

        private User firstApprover;
        private PullRequestApproval pending;

        @BeforeEach
        void headHoldsAPendingApproval() {
            firstApprover = PullRequestApprovalMocks.user("Alan", "Turing");
            pending = PullRequestApprovalMocks.pendingApproval(organizationId, firstApprover);
            review = PullRequestApprovalMocks.reviewWithApproval(pending);
        }

        private void storeAsGiven() {
            when(pullRequestApprovalRepository.saveAndFlush(any(PullRequestApproval.class)))
                    .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));
        }

        @Test
        void checkPostedByAnEarlierAttempt_adoptsItWithoutPostingAndKeepsTheFirstApprover() {
            // Arrange
            passChecksUpToTheReview();
            storeAsGiven();
            when(githubApprovalsClient.findApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, pending.getId().toString()))
                    .thenReturn(Optional.of(CHECK_RUN_ID));

            // Act
            PullRequestApprovalResponse response = service.approve(approver, organizationId, request);

            // Assert
            assertThat(response.id()).isEqualTo(pending.getId());
            assertThat(response.checkRunId()).isEqualTo(CHECK_RUN_ID);
            assertThat(response.approvedById()).isEqualTo(firstApprover.getId());
            verify(githubApprovalsClient, never()).createApprovalCheckRun(anyString(), anyString(), anyString());
            ArgumentCaptor<PullRequestApproval> stored = ArgumentCaptor.forClass(PullRequestApproval.class);
            verify(pullRequestApprovalRepository, times(1)).saveAndFlush(stored.capture());
            assertThat(stored.getValue()).isSameAs(pending);
            assertThat(stored.getValue().getApprovedBy()).isSameAs(firstApprover);
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
        }

        @Test
        void noCheckYet_postsItWithTheApprovalIdAndKeepsTheFirstApprover() {
            // Arrange
            passChecksUpToTheReview();
            storeAsGiven();
            when(githubApprovalsClient.findApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, pending.getId().toString())).thenReturn(Optional.empty());
            when(githubApprovalsClient.createApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, pending.getId().toString())).thenReturn(CHECK_RUN_ID);

            // Act
            PullRequestApprovalResponse response = service.approve(approver, organizationId, request);

            // Assert
            assertThat(response.id()).isEqualTo(pending.getId());
            assertThat(response.checkRunId()).isEqualTo(CHECK_RUN_ID);
            assertThat(response.approvedById()).isEqualTo(firstApprover.getId());
            InOrder order = inOrder(githubApprovalsClient, pullRequestApprovalRepository);
            order.verify(githubApprovalsClient).findApprovalCheckRun(anyString(), anyString(), anyString());
            order.verify(githubApprovalsClient).createApprovalCheckRun(anyString(), anyString(), anyString());
            order.verify(pullRequestApprovalRepository).saveAndFlush(pending);
            verify(pullRequestApprovalRepository, times(1)).saveAndFlush(any(PullRequestApproval.class));
        }

        @Test
        void postRefused_keepsTheApprovalPendingAndPassesTheFailureOn() {
            // Arrange
            passChecksUpToTheReview();
            when(githubApprovalsClient.findApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenReturn(Optional.empty());
            BadGatewayException failure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenThrow(failure);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isSameAs(failure);
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
            verify(pullRequestApprovalRepository, never()).saveAndFlush(any(PullRequestApproval.class));
        }

        @Test
        void postAnswerUnclearAndCheckThenFound_storesItsId() {
            // Arrange
            passChecksUpToTheReview();
            storeAsGiven();
            when(githubApprovalsClient.findApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenReturn(Optional.empty(), Optional.of(CHECK_RUN_ID));
            when(githubApprovalsClient.createApprovalCheckRun(anyString(), anyString(), anyString()))
                    .thenThrow(new GithubOutcomeUnknownException());

            // Act
            PullRequestApprovalResponse response = service.approve(approver, organizationId, request);

            // Assert
            assertThat(response.checkRunId()).isEqualTo(CHECK_RUN_ID);
            verify(githubApprovalsClient, times(2)).findApprovalCheckRun(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.HEAD_SHA, pending.getId().toString());
            verify(pullRequestApprovalRepository, never()).deletePendingById(any());
        }

        @Test
        void refusedCaller_looksUpNothingPostsNothingAndLeavesTheApprovalPending() {
            // Arrange
            passChecksUpToTheReview();
            doThrow(new ForbiddenException(ExceptionDomainKazanError.SEC_PULL_REQUEST_APPROVAL_REFUSED, Map.of()))
                    .when(pullRequestApprovalValidator).ensureApprovable(review,
                            PullRequestApprovalMocks.APPROVER_LOGIN, approver.getId());

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(githubApprovalsClient, pullRequestApprovalRepository);
            assertThat(pending.getCheckRunId()).isNull();
        }

        @Test
        void headMoved_looksUpNothingAndPostsNothing() {
            // Arrange
            passChecksUpToTheReview();
            doThrow(new ConflictException(ExceptionStateError.CONFLICT, Map.of()))
                    .when(pullRequestApprovalValidator).ensureHeadCurrent(review, PullRequestApprovalMocks.HEAD_SHA);

            // Act
            Throwable thrown = catchThrowable(() -> service.approve(approver, organizationId, request));

            // Assert
            assertThat(thrown).isInstanceOf(ConflictException.class);
            verifyNoInteractions(githubApprovalsClient, pullRequestApprovalRepository);
        }
    }
}
