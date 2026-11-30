package com.korur.oba.apps.kazan.pullrequestapproval.scheduler;

// 1. Framework-level
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalCheckAlertConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.properties.PullRequestApprovalProperties;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalCheckAlertService;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kazan.pullrequestapproval.constant.scheduler.PullRequestApprovalCheckSchedulerLogConstant.*;

/**
 * Looks, every 15 minutes, for "Kazan human approval" checks that no stored approval explains, on
 * the open pull requests of every repository listed for approvals and on those closed since the
 * repository's last completed round, and raises one incident per such check. A ruleset accepts that check from the approvals App whoever posts it, so a check
 * without an approval means the App's key was used outside Kazan.
 *
 * The round runs only when the approvals App, the GitHub App that reads pull requests and at
 * least one repository are configured; which of them is missing is logged once at startup. A
 * repository whose checks cannot be read is logged as an error and read again on the next round,
 * from the same mark; the other repositories are read regardless. Every instance runs the round:
 * the incident record per check run, written with the ticket, keeps two instances from alerting
 * twice.
 */
@Component
@RequiredArgsConstructor
public class PullRequestApprovalCheckScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestApprovalCheckScheduler.class);

    private final PullRequestApprovalCheckAlertService pullRequestApprovalCheckAlertService;
    private final PullRequestApprovalProperties pullRequestApprovalProperties;
    private final GithubApprovalsClient githubApprovalsClient;
    private final GithubClient githubClient;
    private final GithubProperties githubProperties;
    private final LoggingService loggingService;

    /**
     * Logs once whether the round runs and, when it does not, what is missing.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logStateOnApplicationReady() {
        if (!githubApprovalsClient.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, DISABLED_APPROVALS_APP);
        } else if (!isGithubAppEnabled()) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, DISABLED_GITHUB_APP);
        } else if (listedRepositories().isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, DISABLED_NO_REPOSITORIES);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, ENABLED,
                    PullRequestApprovalCheckAlertConstant.RECONCILIATION_INTERVAL, listedRepositories().size());
        }
    }

    /**
     * Reads the approval checks of every listed repository.
     */
    @Scheduled(fixedDelayString = PullRequestApprovalCheckAlertConstant.RECONCILIATION_INTERVAL,
            initialDelayString = PullRequestApprovalCheckAlertConstant.RECONCILIATION_INTERVAL)
    public void reconcileChecks() {
        if (!githubApprovalsClient.isConfigured() || !isGithubAppEnabled()) {
            return;
        }
        UUID organizationId = githubProperties.getOrganizationId();
        for (String repository : listedRepositories()) {
            try {
                pullRequestApprovalCheckAlertService.reconcileChecks(organizationId, repository);
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a
                // scheduled job has no caller to rethrow to, the other repositories must still be
                // read, and the next round reads this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, REPOSITORY_FAILED, e, repository);
            }
        }
    }

    private boolean isGithubAppEnabled() {
        return githubClient.isEnabledFor(githubProperties.getOrganizationId());
    }

    /**
     * The listed repositories, trimmed, without blanks and without a second spelling of one
     * repository, since GitHub compares repository names ignoring case.
     */
    private List<String> listedRepositories() {
        Map<String, String> repositories = new LinkedHashMap<>();
        for (String listed : pullRequestApprovalProperties.getRepositories()) {
            if (listed != null && !listed.isBlank()) {
                repositories.putIfAbsent(listed.trim().toLowerCase(Locale.ROOT), listed.trim());
            }
        }
        return List.copyOf(repositories.values());
    }
}
