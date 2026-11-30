package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.constant.service.PullRequestApprovalServiceLogConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.apps.kazan.pullrequestapproval.mapper.PullRequestApprovalMapper;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalService;
import com.korur.oba.apps.kazan.pullrequestapproval.validator.PullRequestApprovalValidator;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of pull request approval write operations.
 *
 * GitHub is read and written under no transaction, so no database
 * connection waits on it: the approval is stored in a transaction of its
 * own, the check is posted with the approval's ID as its external ID, and
 * the check's ID is stored in another transaction.
 *
 * An approval is removed again only when GitHub certainly holds no check
 * for it, so every "Kazan human approval" check the approvals App posts has
 * a stored approval and a check without one can only come from outside
 * Kazan. When GitHub refuses the post, the approval is removed and can be
 * given again, unless another person completed it with an accepted check in
 * the meantime. When GitHub's answer leaves open whether the check exists,
 * the check is looked up by the approval's ID: a check found is stored, and
 * otherwise the approval stays pending, without a check ID, and the failure
 * is passed on. A pending approval does not count as approved; the next
 * person who may approve the head completes it instead of storing another.
 */
@Service
@RequiredArgsConstructor
public class PullRequestApprovalServiceImpl implements PullRequestApprovalService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestApprovalServiceImpl.class);

    private final PullRequestApprovalRepository pullRequestApprovalRepository;
    private final PullRequestApprovalQueryService pullRequestApprovalQueryService;
    private final PullRequestApprovalValidator pullRequestApprovalValidator;
    private final PullRequestApprovalMapper pullRequestApprovalMapper;
    private final AgentValidator agentValidator;
    private final GithubApprovalsClient githubApprovalsClient;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PullRequestApprovalResponse approve(User user, UUID organizationId, PullRequestApprovalRequest request) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_PULL_REQUEST_APPROVE);
        pullRequestApprovalValidator.ensureGithubEnabled(organizationId);
        String approverLogin = pullRequestApprovalValidator.ensureApproverLogin(organizationId, user.getId());
        String repositoryFullName = pullRequestApprovalValidator.ensureRepositoryListed(request.repository());
        pullRequestApprovalValidator.ensureApprovalsAppConfigured(repositoryFullName, request.number());

        PullRequestApprovalReview review = pullRequestApprovalQueryService.reviewPullRequest(organizationId,
                repositoryFullName, request.number());
        pullRequestApprovalValidator.ensureHeadCurrent(review, request.headSha());
        pullRequestApprovalValidator.ensureApprovable(review, approverLogin, user.getId());

        // Every check above passed, so an approval of this head is pending: one with a check is refused.
        PullRequestApproval pending = review.approval();
        PullRequestApproval approval = pending != null ? pending : store(review, organizationId, user);
        long checkRunId = pending != null ? completeCheckRun(approval) : postCheckRun(approval);
        approval.setCheckRunId(checkRunId);
        PullRequestApproval saved = pullRequestApprovalRepository.saveAndFlush(approval);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PullRequestApprovalServiceLogConstant.PULL_REQUEST_APPROVED,
                saved.getId(), saved.getRepositoryFullName(), saved.getNumber(), saved.getHeadSha(), checkRunId,
                saved.getWarnings().length);
        return pullRequestApprovalMapper.toResponse(saved);
    }

    /**
     * Stores the approval of the reviewed head. Flushed at once, so a
     * parallel approval of the same head fails on the unique constraint here
     * and is answered 409: as approved already when that approval holds its
     * check, else as a conflict to retry.
     */
    private PullRequestApproval store(PullRequestApprovalReview review, UUID organizationId, User approver) {
        PullRequestApproval approval = pullRequestApprovalMapper.toEntity(review, organizationId, clock.instant());
        approval.setApprovedBy(approver);
        try {
            return pullRequestApprovalRepository.saveAndFlush(approval);
        } catch (DataIntegrityViolationException exception) {
            pullRequestApprovalValidator.ensureNoParallelApproval(exception, organizationId,
                    review.repositoryFullName(), review.pullRequest().number(), review.pullRequest().headSha());
            throw exception;
        }
    }

    /**
     * Posts the check run of an approval just stored. No earlier post exists
     * for its ID, so a refused post proves this request put no check on
     * GitHub, and {@link #removeRefusedApproval} settles the approval. An
     * unclear answer is settled by {@link #findPostedCheckRun}.
     */
    private long postCheckRun(PullRequestApproval approval) {
        try {
            return createCheckRun(approval);
        } catch (GithubOutcomeUnknownException exception) {
            return findPostedCheckRun(approval, exception);
        } catch (RuntimeException exception) {
            return removeRefusedApproval(approval, exception);
        }
    }

    /**
     * Settles an approval whose check GitHub refused. While the post was
     * under way, another person may have found the approval pending and
     * completed it with a check GitHub accepted. The approval is therefore
     * removed only while it is still pending, and the refusal passed on so it
     * can be given again; a failed removal is logged and kept on the refusal.
     * A completed approval stands, with its check on GitHub, so this request
     * answers with that approval instead of refusing one that holds.
     */
    private long removeRefusedApproval(PullRequestApproval approval, RuntimeException refusal) {
        Optional<Long> completedCheckRunId;
        try {
            completedCheckRunId = removeIfPending(approval.getId());
        } catch (RuntimeException removalFailure) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    PullRequestApprovalServiceLogConstant.APPROVAL_REMOVAL_FAILED, removalFailure, approval.getId());
            refusal.addSuppressed(removalFailure);
            throw refusal;
        }
        if (completedCheckRunId.isPresent()) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    PullRequestApprovalServiceLogConstant.CHECK_RUN_REFUSED_APPROVAL_COMPLETED, refusal,
                    approval.getId(), approval.getRepositoryFullName(), approval.getNumber(), approval.getHeadSha(),
                    completedCheckRunId.get());
            return completedCheckRunId.get();
        }
        loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                PullRequestApprovalServiceLogConstant.CHECK_RUN_REFUSED_APPROVAL_REMOVED, refusal,
                approval.getId(), approval.getRepositoryFullName(), approval.getNumber(), approval.getHeadSha());
        throw refusal;
    }

    /**
     * Removes the approval in a transaction of its own while it is pending.
     * When nothing was removed, the approval holds a check now, or is gone.
     *
     * @return the check run ID another person stored; empty when the approval was removed or is gone
     */
    private Optional<Long> removeIfPending(UUID approvalId) {
        Integer removed = transactionTemplate.execute((TransactionStatus status) ->
                pullRequestApprovalRepository.deletePendingById(approvalId));
        if (removed != null && removed > 0) {
            return Optional.empty();
        }
        return pullRequestApprovalRepository.findById(approvalId).map(PullRequestApproval::getCheckRunId);
    }

    /**
     * Completes a pending approval: adopts the check an earlier attempt
     * posted for it, else posts the check now. The approval is never removed
     * here, because an earlier post may have reached GitHub without GitHub
     * listing it yet, so a refusal now proves nothing about that one.
     */
    private long completeCheckRun(PullRequestApproval approval) {
        Optional<Long> posted = githubApprovalsClient.findApprovalCheckRun(approval.getRepositoryFullName(),
                approval.getHeadSha(), approval.getId().toString());
        if (posted.isPresent()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    PullRequestApprovalServiceLogConstant.PENDING_APPROVAL_CHECK_RUN_FOUND, approval.getId(),
                    posted.get());
            return posted.get();
        }
        try {
            return createCheckRun(approval);
        } catch (GithubOutcomeUnknownException exception) {
            return findPostedCheckRun(approval, exception);
        } catch (RuntimeException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    PullRequestApprovalServiceLogConstant.CHECK_RUN_FAILED_APPROVAL_KEPT, exception,
                    approval.getId(), approval.getRepositoryFullName(), approval.getNumber(), approval.getHeadSha());
            throw exception;
        }
    }

    private long createCheckRun(PullRequestApproval approval) {
        return githubApprovalsClient.createApprovalCheckRun(approval.getRepositoryFullName(),
                approval.getHeadSha(), approval.getId().toString());
    }

    /**
     * Settles a post GitHub may or may not have carried out by looking the
     * check up by the approval's ID. A check found is returned; otherwise the
     * approval stays pending and the unclear failure is passed on, with a
     * failed lookup logged and kept on it.
     */
    private long findPostedCheckRun(PullRequestApproval approval, GithubOutcomeUnknownException failure) {
        Optional<Long> posted;
        try {
            posted = githubApprovalsClient.findApprovalCheckRun(approval.getRepositoryFullName(),
                    approval.getHeadSha(), approval.getId().toString());
        } catch (RuntimeException lookupFailure) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    PullRequestApprovalServiceLogConstant.CHECK_RUN_LOOKUP_FAILED_APPROVAL_PENDING, lookupFailure,
                    approval.getId(), approval.getRepositoryFullName(), approval.getNumber(), approval.getHeadSha());
            failure.addSuppressed(lookupFailure);
            throw failure;
        }
        if (posted.isPresent()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    PullRequestApprovalServiceLogConstant.CHECK_RUN_FOUND_AFTER_UNCLEAR_ANSWER, approval.getId(),
                    posted.get());
            return posted.get();
        }
        loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                PullRequestApprovalServiceLogConstant.CHECK_RUN_UNCLEAR_APPROVAL_PENDING, failure, approval.getId(),
                approval.getRepositoryFullName(), approval.getNumber(), approval.getHeadSha());
        throw failure;
    }
}
