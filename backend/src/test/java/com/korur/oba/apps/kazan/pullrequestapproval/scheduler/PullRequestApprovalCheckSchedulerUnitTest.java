package com.korur.oba.apps.kazan.pullrequestapproval.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalCheckAlertConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.scheduler.PullRequestApprovalCheckSchedulerLogConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.properties.PullRequestApprovalProperties;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalCheckAlertService;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class PullRequestApprovalCheckSchedulerUnitTest {

    private static final String FIRST_REPOSITORY = "korurlabs/first";
    private static final String SECOND_REPOSITORY = "korurlabs/second";

    @Mock
    private PullRequestApprovalCheckAlertService pullRequestApprovalCheckAlertService;
    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private GithubClient githubClient;
    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final PullRequestApprovalProperties pullRequestApprovalProperties = new PullRequestApprovalProperties();
    private final GithubProperties githubProperties = new GithubProperties();

    private PullRequestApprovalCheckScheduler scheduler;

    @BeforeEach
    void setUp() {
        githubProperties.setOrganizationId(organizationId);
        pullRequestApprovalProperties.setRepositories(new ArrayList<>(List.of(FIRST_REPOSITORY, SECOND_REPOSITORY)));
        scheduler = new PullRequestApprovalCheckScheduler(pullRequestApprovalCheckAlertService,
                pullRequestApprovalProperties, githubApprovalsClient, githubClient, githubProperties, loggingService);
    }

    private void configureBothApps() {
        when(githubApprovalsClient.isConfigured()).thenReturn(true);
        when(githubClient.isEnabledFor(organizationId)).thenReturn(true);
    }

    @Test
    void reconcileChecks_bothAppsConfigured_readsEveryListedRepositoryOnceIgnoringCase() {
        // Arrange
        configureBothApps();
        pullRequestApprovalProperties.getRepositories().add(" KorurLabs/First ");
        pullRequestApprovalProperties.getRepositories().add(" ");

        // Act
        scheduler.reconcileChecks();

        // Assert
        InOrder order = inOrder(pullRequestApprovalCheckAlertService);
        order.verify(pullRequestApprovalCheckAlertService).reconcileChecks(organizationId, FIRST_REPOSITORY);
        order.verify(pullRequestApprovalCheckAlertService).reconcileChecks(organizationId, SECOND_REPOSITORY);
        verify(pullRequestApprovalCheckAlertService, times(2)).reconcileChecks(eq(organizationId), anyString());
    }

    @Test
    void reconcileChecks_approvalsAppNotConfigured_doesNothing() {
        // Arrange
        when(githubApprovalsClient.isConfigured()).thenReturn(false);

        // Act
        scheduler.reconcileChecks();

        // Assert
        verifyNoInteractions(pullRequestApprovalCheckAlertService, githubClient);
    }

    @Test
    void reconcileChecks_githubAppNotEnabled_doesNothing() {
        // Arrange
        when(githubApprovalsClient.isConfigured()).thenReturn(true);
        when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

        // Act
        scheduler.reconcileChecks();

        // Assert
        verifyNoInteractions(pullRequestApprovalCheckAlertService);
    }

    @Test
    void reconcileChecks_oneRepositoryFails_logsTheErrorAndStillReadsTheOthers() {
        // Arrange
        configureBothApps();
        BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        when(pullRequestApprovalCheckAlertService.reconcileChecks(organizationId, FIRST_REPOSITORY))
                .thenThrow(failure);

        // Act
        scheduler.reconcileChecks();

        // Assert
        verify(loggingService).error(any(), eq(LogLayer.SCHEDULER),
                eq(PullRequestApprovalCheckSchedulerLogConstant.REPOSITORY_FAILED), eq(failure),
                eq(FIRST_REPOSITORY));
        verify(pullRequestApprovalCheckAlertService).reconcileChecks(organizationId, SECOND_REPOSITORY);
    }

    @Test
    void reconcileChecks_repositoryFailedLastRound_isReadAgainNextRound() {
        // Arrange
        configureBothApps();
        BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        when(pullRequestApprovalCheckAlertService.reconcileChecks(organizationId, FIRST_REPOSITORY))
                .thenThrow(failure).thenReturn(1);

        // Act
        scheduler.reconcileChecks();
        scheduler.reconcileChecks();

        // Assert
        verify(pullRequestApprovalCheckAlertService, times(2)).reconcileChecks(organizationId, FIRST_REPOSITORY);
        verify(loggingService, times(1)).error(any(), eq(LogLayer.SCHEDULER),
                eq(PullRequestApprovalCheckSchedulerLogConstant.REPOSITORY_FAILED), eq(failure),
                eq(FIRST_REPOSITORY));
    }

    @Test
    void reconcileChecks_schedule_runsEveryFifteenMinutes() throws NoSuchMethodException {
        // Arrange
        Scheduled scheduled = PullRequestApprovalCheckScheduler.class.getMethod("reconcileChecks")
                .getAnnotation(Scheduled.class);

        // Act
        Duration interval = Duration.parse(scheduled.fixedDelayString());

        // Assert
        assertThat(scheduled.fixedDelayString()).isEqualTo(PullRequestApprovalCheckAlertConstant.RECONCILIATION_INTERVAL);
        assertThat(interval).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void logStateOnApplicationReady_approvalsAppNotConfigured_logsThatTheJobIsOff() {
        // Arrange
        when(githubApprovalsClient.isConfigured()).thenReturn(false);

        // Act
        scheduler.logStateOnApplicationReady();

        // Assert
        verify(loggingService).info(any(), eq(LogLayer.SCHEDULER),
                eq(PullRequestApprovalCheckSchedulerLogConstant.DISABLED_APPROVALS_APP));
    }

    @Test
    void logStateOnApplicationReady_noRepositoryListed_logsThatTheJobIsOff() {
        // Arrange
        configureBothApps();
        pullRequestApprovalProperties.setRepositories(new ArrayList<>());

        // Act
        scheduler.logStateOnApplicationReady();

        // Assert
        verify(loggingService).info(any(), eq(LogLayer.SCHEDULER),
                eq(PullRequestApprovalCheckSchedulerLogConstant.DISABLED_NO_REPOSITORIES));
    }
}
