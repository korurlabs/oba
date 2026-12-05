package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.constant.AlertIncidentConstant;
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalCheckAlertConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApprovalCheckMark;
import com.korur.oba.apps.kazan.pullrequestapproval.properties.PullRequestApprovalProperties;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalCheckAlertRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalCheckMarkRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalCheckAlertService;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kazan.pullrequestapproval.constant.service.PullRequestApprovalCheckAlertServiceLogConstant.*;

/**
 * Implementation of PullRequestApprovalCheckAlertService.
 *
 * Kazan stores an approval before it posts the check, and removes it only when GitHub refuses
 * the check, so every check Kazan posted carries the ID of a stored approval. A passing check
 * that carries none was posted with the approvals App's key outside Kazan's approval flow.
 *
 * A forged check is posted to merge, and the merge can follow at once, so each round reads the
 * pull requests closed since the repository's mark as well as the open ones. The mark moves only
 * after a round that read the repository without an error, so no closed pull request is skipped,
 * also after a failed round or while oba was down.
 */
@Service
@RequiredArgsConstructor
public class PullRequestApprovalCheckAlertServiceImpl implements PullRequestApprovalCheckAlertService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestApprovalCheckAlertServiceImpl.class);
    private static final Pattern HEAD_SHA = Pattern.compile(PullRequestApprovalConstant.HEAD_SHA_REGEX);

    private final PullRequestApprovalRepository pullRequestApprovalRepository;
    private final PullRequestApprovalCheckAlertRepository pullRequestApprovalCheckAlertRepository;
    private final PullRequestApprovalCheckMarkRepository pullRequestApprovalCheckMarkRepository;
    private final PullRequestApprovalProperties pullRequestApprovalProperties;
    private final GithubClient githubClient;
    private final GithubApprovalsClient githubApprovalsClient;
    private final ObaIncidentReporter obaIncidentReporter;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Holds no transaction over the GitHub calls, which may wait for seconds; each incident and the
     * mark get their own short transaction.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int reconcileChecks(UUID organizationId, String repositoryFullName) {
        // The database keeps microseconds, so the mark it stores is the instant this round used.
        Instant roundStartedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        String markRepository = repositoryFullName.toLowerCase(Locale.ROOT);
        Instant closedSince = closedSince(organizationId, markRepository, roundStartedAt);
        List<GithubPullRequestPayload> openPullRequests = githubClient.listOpenPullRequests(repositoryFullName);
        List<GithubPullRequestPayload> closedPullRequests =
                githubClient.listClosedPullRequestsUpdatedSince(repositoryFullName, closedSince);
        List<GithubPullRequestPayload> pullRequests = new ArrayList<>(openPullRequests);
        pullRequests.addAll(closedPullRequests);
        Set<String> readHeads = new HashSet<>();
        int raised = 0;
        for (GithubPullRequestPayload pullRequest : pullRequests) {
            raised += reconcileHead(organizationId, repositoryFullName, pullRequest, readHeads);
        }
        transactionTemplate.executeWithoutResult((TransactionStatus status) ->
                pullRequestApprovalCheckMarkRepository.advance(organizationId, markRepository, roundStartedAt));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, REPOSITORY_CHECKED, repositoryFullName,
                openPullRequests.size(), closedPullRequests.size(), closedSince, readHeads.size(), raised,
                roundStartedAt);
        return raised;
    }

    /**
     * The earliest change of a closed pull request this round reads: the repository's mark less
     * {@link PullRequestApprovalCheckAlertConstant#CLOSED_READ_OVERLAP}, or, before the first
     * round that completed, the configured initial lookback before this round.
     */
    private Instant closedSince(UUID organizationId, String markRepository, Instant roundStartedAt) {
        return pullRequestApprovalCheckMarkRepository
                .findByOrganizationIdAndRepositoryFullName(organizationId, markRepository)
                .map((PullRequestApprovalCheckMark mark) ->
                        mark.getCheckedUntil().minus(PullRequestApprovalCheckAlertConstant.CLOSED_READ_OVERLAP))
                .orElseGet(() -> roundStartedAt.minus(pullRequestApprovalProperties.getCheckAlertInitialLookback()));
    }

    /**
     * Reads the approval check runs on one pull request's head, unless another pull request of this
     * round had the same head, and raises the incidents they call for.
     *
     * @return the number of incidents raised
     */
    private int reconcileHead(UUID organizationId, String repositoryFullName, GithubPullRequestPayload pullRequest,
                              Set<String> readHeads) {
        String headSha = pullRequest.headSha();
        if (headSha == null || !HEAD_SHA.matcher(headSha).matches()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, HEAD_SHA_MALFORMED, pullRequest.number(),
                    repositoryFullName, headSha);
            return 0;
        }
        // Check runs belong to a commit, so a head shared by two pull requests is read once.
        if (!readHeads.add(headSha)) {
            return 0;
        }
        GithubApprovalCheckRunListPayload checkRuns =
                githubApprovalsClient.listApprovalCheckRuns(repositoryFullName, headSha);
        int raised = 0;
        // A passing check could hide among the runs beyond the read limit, so reaching it alerts too.
        if (!checkRuns.complete() && raiseLimitIncident(organizationId, repositoryFullName, pullRequest)) {
            raised++;
        }
        for (GithubApprovalCheckRunPayload checkRun : checkRuns.checkRuns()) {
            if (checkRun.passing()
                    && !isExplainedByApproval(organizationId, repositoryFullName, headSha, checkRun)
                    && raiseIncident(organizationId, repositoryFullName, pullRequest, checkRun)) {
                raised++;
            }
        }
        return raised;
    }

    /**
     * Tells whether a stored approval explains a check run: the approval whose ID the check
     * carries as its external ID, in the same organization and repository and on the same
     * commit. A pending approval counts, because its check may exist while GitHub's answer was
     * lost. An external ID that is no approval ID explains nothing.
     */
    private boolean isExplainedByApproval(UUID organizationId, String repositoryFullName, String headSha,
                                          GithubApprovalCheckRunPayload checkRun) {
        Optional<UUID> approvalId = parseApprovalId(checkRun.externalId());
        if (approvalId.isEmpty()) {
            return false;
        }
        Optional<PullRequestApproval> approval = pullRequestApprovalRepository.findById(approvalId.get());
        return approval.isPresent()
                && organizationId.equals(approval.get().getOrganizationId())
                && repositoryFullName.equalsIgnoreCase(approval.get().getRepositoryFullName())
                && headSha.equalsIgnoreCase(approval.get().getHeadSha());
    }

    private static Optional<UUID> parseApprovalId(String externalId) {
        if (externalId == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(externalId));
        } catch (IllegalArgumentException e) {
            // rule-10-no-op -- reason: whoever posts a check chooses its external ID; one that is
            // no UUID names no approval, and the caller alerts on the check as unexplained.
            return Optional.empty();
        }
    }

    /**
     * Records the check run and reports its incident in one transaction: a second instance that
     * sees the same check waits for this one and then records nothing, and a report that fails
     * rolls the record back, so the next round tries again.
     *
     * @return true when this call raised the incident, false when the check run raised one before
     */
    private boolean raiseIncident(UUID organizationId, String repositoryFullName, GithubPullRequestPayload pullRequest,
                                  GithubApprovalCheckRunPayload checkRun) {
        Boolean raised = transactionTemplate.execute((TransactionStatus status) -> {
            int recorded = pullRequestApprovalCheckAlertRepository.insertIfAbsent(checkRun.id(), repositoryFullName,
                    pullRequest.number(), pullRequest.headSha(), organizationId);
            if (recorded == 0) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CHECK_ALREADY_ALERTED, checkRun.id(),
                        pullRequest.headSha(), repositoryFullName);
                return false;
            }
            IncidentOutcome outcome = obaIncidentReporter.report(organizationId,
                    PullRequestApprovalCheckAlertConstant.INCIDENT_SYSTEM,
                    toIncidentReport(repositoryFullName, pullRequest, checkRun));
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, CHECK_WITHOUT_APPROVAL, checkRun.id(),
                    pullRequest.headSha(), repositoryFullName, pullRequest.number(),
                    shownExternalId(checkRun.externalId()), outcome);
            return true;
        });
        return Boolean.TRUE.equals(raised);
    }

    /**
     * Records the head and reports its read limit incident in one transaction, as
     * {@link #raiseIncident} does for a check run, so one head raises one such incident.
     *
     * @return true when this call raised the incident, false when the head raised one before
     */
    private boolean raiseLimitIncident(UUID organizationId, String repositoryFullName,
                                       GithubPullRequestPayload pullRequest) {
        Boolean raised = transactionTemplate.execute((TransactionStatus status) -> {
            int recorded = pullRequestApprovalCheckAlertRepository.insertHeadIfAbsent(repositoryFullName,
                    pullRequest.number(), pullRequest.headSha(), organizationId);
            if (recorded == 0) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, HEAD_ALREADY_ALERTED, pullRequest.headSha(),
                        repositoryFullName);
                return false;
            }
            IncidentOutcome outcome = obaIncidentReporter.report(organizationId,
                    PullRequestApprovalCheckAlertConstant.INCIDENT_SYSTEM,
                    toLimitIncidentReport(repositoryFullName, pullRequest));
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, CHECK_RUNS_OVER_LIMIT, pullRequest.headSha(),
                    repositoryFullName, pullRequest.number(), outcome);
            return true;
        });
        return Boolean.TRUE.equals(raised);
    }

    private static IncidentReport toLimitIncidentReport(String repositoryFullName,
                                                        GithubPullRequestPayload pullRequest) {
        String key = PullRequestApprovalCheckAlertConstant.LIMIT_INCIDENT_KEY_PREFIX + pullRequest.headSha();
        String title = PullRequestApprovalCheckAlertConstant.LIMIT_TITLE_PREFIX + repositoryFullName
                + PullRequestApprovalCheckAlertConstant.TITLE_NUMBER_SEPARATOR + pullRequest.number();
        String description = PullRequestApprovalCheckAlertConstant.LIMIT_DESCRIPTION_INTRO
                + PullRequestApprovalCheckAlertConstant.SECTION_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_REPOSITORY + repositoryFullName
                + PullRequestApprovalCheckAlertConstant.LINE_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_PULL_REQUEST + pullRequest.url()
                + PullRequestApprovalCheckAlertConstant.LINE_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_COMMIT + pullRequest.headSha()
                + PullRequestApprovalCheckAlertConstant.SECTION_BREAK
                + PullRequestApprovalCheckAlertConstant.LIMIT_DESCRIPTION_ACTION;
        return new IncidentReport(key, cut(title, AlertIncidentConstant.TITLE_MAX_LENGTH),
                cut(description, AlertIncidentConstant.DESCRIPTION_MAX_LENGTH));
    }

    private static IncidentReport toIncidentReport(String repositoryFullName, GithubPullRequestPayload pullRequest,
                                                   GithubApprovalCheckRunPayload checkRun) {
        String key = PullRequestApprovalCheckAlertConstant.INCIDENT_KEY_PREFIX + checkRun.id();
        String title = PullRequestApprovalCheckAlertConstant.TITLE_PREFIX + repositoryFullName
                + PullRequestApprovalCheckAlertConstant.TITLE_NUMBER_SEPARATOR + pullRequest.number();
        String description = PullRequestApprovalCheckAlertConstant.DESCRIPTION_INTRO
                + PullRequestApprovalCheckAlertConstant.SECTION_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_REPOSITORY + repositoryFullName
                + PullRequestApprovalCheckAlertConstant.LINE_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_PULL_REQUEST + pullRequest.url()
                + PullRequestApprovalCheckAlertConstant.LINE_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_COMMIT + pullRequest.headSha()
                + PullRequestApprovalCheckAlertConstant.LINE_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_CHECK_RUN + checkRun.id()
                + PullRequestApprovalCheckAlertConstant.LINE_BREAK
                + PullRequestApprovalCheckAlertConstant.LABEL_EXTERNAL_ID + shownExternalId(checkRun.externalId())
                + PullRequestApprovalCheckAlertConstant.SECTION_BREAK
                + PullRequestApprovalCheckAlertConstant.DESCRIPTION_ACTION;
        return new IncidentReport(key, cut(title, AlertIncidentConstant.TITLE_MAX_LENGTH),
                cut(description, AlertIncidentConstant.DESCRIPTION_MAX_LENGTH));
    }

    /**
     * Shows an external ID that whoever posted the check chose: only plain reference characters,
     * at most {@link PullRequestApprovalCheckAlertConstant#EXTERNAL_ID_MAX_LENGTH} of them, so it
     * cannot carry a link or formatting into the ticket or the log.
     */
    private static String shownExternalId(String externalId) {
        if (externalId == null) {
            return PullRequestApprovalCheckAlertConstant.NO_EXTERNAL_ID;
        }
        String plain = PullRequestApprovalCheckAlertConstant.EXTERNAL_ID_UNSAFE_CHARACTERS.matcher(externalId)
                .replaceAll("");
        String shown = cut(plain, PullRequestApprovalCheckAlertConstant.EXTERNAL_ID_MAX_LENGTH);
        return shown.isEmpty() ? PullRequestApprovalCheckAlertConstant.NO_EXTERNAL_ID : shown;
    }

    private static String cut(String text, int maxLength) {
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }
}
