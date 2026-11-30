package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalCheckAlertConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalCheckAlertRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class PullRequestApprovalCheckAlertServiceImplUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final String HEAD_SHA = PullRequestApprovalMocks.HEAD_SHA;
    private static final long CHECK_RUN_ID = 5012345678L;

    @Mock
    private PullRequestApprovalRepository pullRequestApprovalRepository;
    @Mock
    private PullRequestApprovalCheckAlertRepository pullRequestApprovalCheckAlertRepository;
    @Mock
    private GithubClient githubClient;
    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private ObaIncidentReporter obaIncidentReporter;
    @Mock
    private PlatformTransactionManager transactionManager;

    private final UUID organizationId = UUID.randomUUID();

    private User approver;
    private PullRequestApprovalCheckAlertServiceImpl service;

    @BeforeEach
    void setUp() {
        approver = PullRequestApprovalMocks.user("Ada", "Lovelace");
        service = new PullRequestApprovalCheckAlertServiceImpl(pullRequestApprovalRepository,
                pullRequestApprovalCheckAlertRepository, githubClient, githubApprovalsClient, obaIncidentReporter,
                new TransactionTemplate(transactionManager), new LoggingService());
    }

    private void openPullRequests(GithubPullRequestPayload... pullRequests) {
        when(githubClient.listOpenPullRequests(REPOSITORY)).thenReturn(List.of(pullRequests));
    }

    private void checkRunsOn(String headSha, GithubApprovalCheckRunPayload... checkRuns) {
        when(githubApprovalsClient.listApprovalCheckRuns(REPOSITORY, headSha)).thenReturn(List.of(checkRuns));
    }

    /**
     * Claims like the unique check run ID in the database: the first claim of a check run is
     * recorded, every later one records nothing.
     */
    private void claimLikeTheDatabase() {
        Set<Long> claimed = new HashSet<>();
        when(pullRequestApprovalCheckAlertRepository.insertIfAbsent(anyLong(), anyString(), anyInt(), anyString(),
                any(UUID.class)))
                .thenAnswer((InvocationOnMock invocation) -> claimed.add(invocation.getArgument(0)) ? 1 : 0);
    }

    private void reportCreatesTicket() {
        when(obaIncidentReporter.report(eq(organizationId), eq(PullRequestApprovalCheckAlertConstant.INCIDENT_SYSTEM),
                any(IncidentReport.class))).thenReturn(IncidentOutcome.CREATED);
    }

    private PullRequestApproval storedApproval(String headSha) {
        PullRequestApproval approval = PullRequestApprovalMocks.approval(organizationId, approver);
        approval.setHeadSha(headSha);
        when(pullRequestApprovalRepository.findById(approval.getId())).thenReturn(Optional.of(approval));
        return approval;
    }

    private static GithubApprovalCheckRunPayload passing(long id, String externalId) {
        return new GithubApprovalCheckRunPayload(id, externalId, true);
    }

    @Nested
    class CheckWithoutApproval {

        @Test
        void passingCheckWithUnknownApprovalId_raisesOneIncidentAndRecordsTheCheckRun() {
            // Arrange
            String unknownApprovalId = UUID.randomUUID().toString();
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, unknownApprovalId));
            when(pullRequestApprovalRepository.findById(UUID.fromString(unknownApprovalId)))
                    .thenReturn(Optional.empty());
            claimLikeTheDatabase();
            reportCreatesTicket();

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isEqualTo(1);
            verify(pullRequestApprovalCheckAlertRepository).insertIfAbsent(CHECK_RUN_ID, REPOSITORY,
                    PullRequestApprovalMocks.NUMBER, HEAD_SHA, organizationId);
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId),
                    eq(PullRequestApprovalCheckAlertConstant.INCIDENT_SYSTEM), report.capture());
            assertThat(report.getValue().key())
                    .isEqualTo(PullRequestApprovalCheckAlertConstant.INCIDENT_KEY_PREFIX + CHECK_RUN_ID);
            assertThat(report.getValue().title()).contains(REPOSITORY, "#" + PullRequestApprovalMocks.NUMBER);
            assertThat(report.getValue().description()).contains(HEAD_SHA, String.valueOf(CHECK_RUN_ID),
                    unknownApprovalId);
            verify(transactionManager).commit(any());
        }

        @Test
        void approvalOfTheSameIdOnAnotherHead_doesNotExplainTheCheckAndRaisesAnIncident() {
            // Arrange
            PullRequestApproval approval = storedApproval(PullRequestApprovalMocks.OTHER_HEAD_SHA);
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, approval.getId().toString()));
            claimLikeTheDatabase();
            reportCreatesTicket();

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isEqualTo(1);
            verify(obaIncidentReporter).report(eq(organizationId), anyString(), any(IncidentReport.class));
        }

        @Test
        void approvalOfAnotherOrganization_doesNotExplainTheCheckAndRaisesAnIncident() {
            // Arrange
            PullRequestApproval approval = PullRequestApprovalMocks.approval(UUID.randomUUID(), approver);
            when(pullRequestApprovalRepository.findById(approval.getId())).thenReturn(Optional.of(approval));
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, approval.getId().toString()));
            claimLikeTheDatabase();
            reportCreatesTicket();

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isEqualTo(1);
        }

        @Test
        void externalIdThatIsNoApprovalId_raisesAnIncidentShowingOnlyPlainCharacters() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, "[click](https://evil.example)"));
            claimLikeTheDatabase();
            reportCreatesTicket();

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isEqualTo(1);
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId), anyString(), report.capture());
            assertThat(report.getValue().description())
                    .contains(PullRequestApprovalCheckAlertConstant.LABEL_EXTERNAL_ID + "clickhttps:evil.example")
                    .doesNotContain("[click]", "evil.example)");
            verifyNoInteractions(pullRequestApprovalRepository);
        }

        @Test
        void checkWithoutExternalId_raisesAnIncident() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, null));
            claimLikeTheDatabase();
            reportCreatesTicket();

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isEqualTo(1);
            verifyNoInteractions(pullRequestApprovalRepository);
        }

        @Test
        void secondRound_doesNotAlertAgain() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, null));
            claimLikeTheDatabase();
            reportCreatesTicket();

            // Act
            int firstRound = service.reconcileChecks(organizationId, REPOSITORY);
            int secondRound = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(firstRound).isEqualTo(1);
            assertThat(secondRound).isZero();
            verify(pullRequestApprovalCheckAlertRepository, times(2)).insertIfAbsent(CHECK_RUN_ID, REPOSITORY,
                    PullRequestApprovalMocks.NUMBER, HEAD_SHA, organizationId);
            verify(obaIncidentReporter, times(1)).report(any(UUID.class), anyString(), any(IncidentReport.class));
        }

        @Test
        void reportFails_throwsAndRollsTheRecordBackSoTheNextRoundTriesAgain() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, null));
            claimLikeTheDatabase();
            when(obaIncidentReporter.report(any(UUID.class), anyString(), any(IncidentReport.class)))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

            // Act
            Throwable thrown = catchThrowable(() -> service.reconcileChecks(organizationId, REPOSITORY));

            // Assert
            assertThat(thrown).isInstanceOf(NotFoundException.class);
            verify(transactionManager).rollback(any());
            verify(transactionManager, never()).commit(any());
        }
    }

    @Nested
    class NothingToAlert {

        @Test
        void passingCheckOfAStoredApprovalOnTheSameHead_raisesNothing() {
            // Arrange
            PullRequestApproval approval = storedApproval(HEAD_SHA.toUpperCase());
            approval.setRepositoryFullName(REPOSITORY.toUpperCase());
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, approval.getId().toString()));

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isZero();
            verifyNoInteractions(pullRequestApprovalCheckAlertRepository, obaIncidentReporter, transactionManager);
        }

        @Test
        void checkOfAStoredApprovalWithAnotherStoredCheckRunId_raisesNothing() {
            // Arrange
            PullRequestApproval approval = storedApproval(HEAD_SHA);
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(approval.getCheckRunId() + 1, approval.getId().toString()));

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isZero();
            verifyNoInteractions(obaIncidentReporter);
        }

        @Test
        void checkOfAPendingApproval_raisesNothing() {
            // Arrange
            PullRequestApproval approval = PullRequestApprovalMocks.pendingApproval(organizationId, approver);
            when(pullRequestApprovalRepository.findById(approval.getId())).thenReturn(Optional.of(approval));
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, passing(CHECK_RUN_ID, approval.getId().toString()));

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isZero();
            verifyNoInteractions(obaIncidentReporter);
        }

        @Test
        void checkThatDoesNotPass_raisesNothingWithoutLookingForAnApproval() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA, new GithubApprovalCheckRunPayload(CHECK_RUN_ID, null, false));

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isZero();
            verifyNoInteractions(pullRequestApprovalRepository, pullRequestApprovalCheckAlertRepository,
                    obaIncidentReporter);
        }

        @Test
        void noApprovalCheckOfTheApprovalsApp_raisesNothing() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            checkRunsOn(HEAD_SHA);

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isZero();
            verifyNoInteractions(pullRequestApprovalCheckAlertRepository, obaIncidentReporter);
        }

        @Test
        void headSharedByTwoPullRequests_isReadOnce() {
            // Arrange
            GithubPullRequestPayload first = PullRequestApprovalMocks.pullRequest(
                    PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA);
            GithubPullRequestPayload second = new GithubPullRequestPayload(first.number() + 1, first.title(),
                    first.state(), first.authorLogin(), first.updatedAt(), first.url(), first.headRef(),
                    first.baseRef(), HEAD_SHA);
            openPullRequests(first, second);
            checkRunsOn(HEAD_SHA);

            // Act
            service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            verify(githubApprovalsClient, times(1)).listApprovalCheckRuns(REPOSITORY, HEAD_SHA);
        }

        @Test
        void headThatIsNoFullCommitSha_isSkippedWithoutReadingItsChecks() {
            // Arrange
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, "main"));

            // Act
            int raised = service.reconcileChecks(organizationId, REPOSITORY);

            // Assert
            assertThat(raised).isZero();
            verifyNoInteractions(githubApprovalsClient, obaIncidentReporter);
        }
    }

    @Nested
    class GithubFailure {

        @Test
        void pullRequestsCannotBeRead_throwsToTheCallerAndRaisesNothing() {
            // Arrange
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubClient.listOpenPullRequests(REPOSITORY)).thenThrow(failure);

            // Act
            Throwable thrown = catchThrowable(() -> service.reconcileChecks(organizationId, REPOSITORY));

            // Assert
            assertThat(thrown).isSameAs(failure);
            verifyNoInteractions(githubApprovalsClient, pullRequestApprovalCheckAlertRepository, obaIncidentReporter);
        }

        @Test
        void checkRunsCannotBeRead_throwsToTheCallerAndRaisesNothing() {
            // Arrange
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            openPullRequests(PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN, HEAD_SHA));
            when(githubApprovalsClient.listApprovalCheckRuns(REPOSITORY, HEAD_SHA)).thenThrow(failure);

            // Act
            Throwable thrown = catchThrowable(() -> service.reconcileChecks(organizationId, REPOSITORY));

            // Assert
            assertThat(thrown).isSameAs(failure);
            verifyNoInteractions(pullRequestApprovalCheckAlertRepository, obaIncidentReporter);
        }
    }
}
