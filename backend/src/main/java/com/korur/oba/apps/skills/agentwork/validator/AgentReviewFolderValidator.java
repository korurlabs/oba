package com.korur.oba.apps.skills.agentwork.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewExceptionLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.internal.AgentReviewRepositoryInternal;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.util.RepositoryPathUtil;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Validator for the folder an entry of the review list limits the reviewer agent to: whether a pull request or an
 * agent's plan lies inside it. Whatever is unknown never counts as inside, because then a person decides.
 * A refusal answers a request the agent may not make, an expected 4xx and no server fault, so it is logged at warn,
 * as {@link AgentReviewValidator} does. Start and end of a check are logged at debug, and a failed read at error.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Component
@RequiredArgsConstructor
public class AgentReviewFolderValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReviewFolderValidator.class);
    private final AgentReviewProperties agentReviewProperties;
    private final GithubApprovalsClient githubApprovalsClient;
    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentTicketReader agentTicketReader;
    private final LoggingService loggingService;

    /**
     * Tells whether the review list limits the reviewer agent to a folder of the repository.
     *
     * @param repository the repository as "owner/name", or null
     * @return true only for a listed entry with a folder
     */
    public boolean isLimitedToFolder(String repository) {
        // A repository that is not listed has no folder either.
        AgentReviewRepositoryInternal listed = agentReviewProperties.findListedRepository(repository).orElse(null);
        return isFolderEntry(listed);
    }

    /**
     * Tells whether every file one head of a pull request changes lies below the folder, before and after a rename.
     *
     * @param repository    the repository as "owner/name", or null
     * @param number        the pull request number, for the log
     * @param baseRef       the branch the pull request merges into; only the default branch can make it inside
     * @param defaultBranch the repository's default branch, null when GitHub named none
     * @param headSha       the commit that is judged, or null
     * @return the state of this head; the reviewer agent may decide the pull request only when it is inside
     */
    public AgentReviewFolderState judgePullRequest(String repository, int number, String baseRef, String defaultBranch,
                                                   String headSha) {
        // Record which head is judged.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentReviewExceptionLogConstant.PR_FOLDER_CHECKING, repository, number, headSha);
        // The review list says whether the agent is limited to a folder of the repository.
        AgentReviewRepositoryInternal listed = agentReviewProperties.findListedRepository(repository).orElse(null);
        // Without a folder, or with a head or base that cannot fit, the files make no difference.
        boolean comparisonNeeded = isComparisonNeeded(listed, baseRef, defaultBranch, headSha);
        // The files are read for this very head, because a later push can change others.
        GithubComparisonPayload changes = findComparison(comparisonNeeded, repository, number, defaultBranch, headSha);
        // Old paths of renamed files are judged as well.
        List<String> changedPaths = selectChangedPaths(changes);
        // One path outside is enough to leave the pull request to a person; the folder itself is no file inside it.
        boolean everyPathInside = isEveryPathInside(listed, changedPaths, false);
        // Files that fit are not enough when the head could not be read or lacks commits of the default branch.
        AgentReviewFolderState state = decideFolderState(comparisonNeeded, changes, everyPathInside);
        // Record the answer, to explain why the agent did or did not act.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentReviewExceptionLogConstant.PR_FOLDER_CHECKED, repository, number, headSha, state);
        return state;
    }

    /**
     * Ensures a pull request is inside the folder, by a state already judged, so GitHub is not asked a second time.
     *
     * @param state      the answer of {@link #judgePullRequest} for this head
     * @param repository the repository as "owner/name"
     * @param number     the pull request number
     * @param headSha    the commit that was judged
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_REVIEW_OUTSIDE_FOLDER}
     */
    public void ensurePullRequestInsideFolder(AgentReviewFolderState state, String repository, int number,
                                              String headSha) {
        // A person decides a pull request that is not inside the folder.
        refuseWhenOutside(state == AgentReviewFolderState.INSIDE, AgentReviewExceptionLogConstant.PR_OUTSIDE_FOLDER,
                repository, number, headSha, state);
    }

    /**
     * Tells whether the file scope of a live ticket's plan that leads to a pull request is the folder or below it.
     *
     * @param organizationId the organization the caller acts in
     * @param repository     the repository as "owner/name", or null
     * @param planVersionId  the Skills plan version
     * @return true when the reviewer agent may decide the plan; false also for an unlisted repository
     */
    public boolean isPlanInsideFolder(UUID organizationId, String repository, UUID planVersionId) {
        // Record which plan is judged.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.PLAN_FOLDER_CHECKING,
                repository, planVersionId);
        // The review list says whether the agent is limited to a folder of the repository.
        AgentReviewRepositoryInternal listed = agentReviewProperties.findListedRepository(repository).orElse(null);
        // Only a plan of this organization and repository that leads to a pull request has paths to judge.
        List<String> plannedPaths = findPlannedPaths(listed, organizationId, repository, planVersionId);
        // One path outside is enough to leave the plan to a person; a scope may name the folder itself.
        boolean inside = isEveryPathInside(listed, plannedPaths, true);
        // Record the answer, to explain why the agent did or did not act.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.PLAN_FOLDER_CHECKED,
                repository, planVersionId, inside);
        return inside;
    }

    /**
     * Ensures an agent's plan is inside the folder, judged as in {@link #isPlanInsideFolder}.
     *
     * @param organizationId the organization the caller acts in
     * @param repository     the repository as "owner/name", or null
     * @param planVersionId  the Skills plan version
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_REVIEW_OUTSIDE_FOLDER}
     */
    public void ensurePlanInsideFolder(UUID organizationId, String repository, UUID planVersionId) {
        // A person decides a plan that is not inside the folder.
        refuseWhenOutside(isPlanInsideFolder(organizationId, repository, planVersionId),
                AgentReviewExceptionLogConstant.PLAN_OUTSIDE_FOLDER, repository, planVersionId);
    }

    private boolean isFolderEntry(AgentReviewRepositoryInternal listed) {
        return listed != null && listed.folder() != null;
    }

    private boolean isComparisonNeeded(AgentReviewRepositoryInternal listed, String baseRef, String defaultBranch,
                                       String headSha) {
        // GitHub is asked only for a folder, a merge into the default branch and a head that is known.
        return listed != null && listed.folder() != null && defaultBranch != null && defaultBranch.equals(baseRef)
                && headSha != null;
    }

    private GithubComparisonPayload findComparison(boolean comparisonNeeded, String repository, int number,
                                                   String defaultBranch, String headSha) {
        if (!comparisonNeeded) {
            return null;
        }
        try {
            return githubApprovalsClient.compareCommits(repository,
                    GithubConstant.BRANCH_REF_PREFIX + defaultBranch, headSha).orElse(null);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for alerting; an unread head is never judged inside.
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.PR_FILES_NOT_READ,
                    failure, repository, number, headSha);
            return null;
        }
    }

    private List<String> selectChangedPaths(GithubComparisonPayload changes) {
        // A list that is missing, unread or cut off, or of a head without own commits, gives no path to judge.
        if (changes == null || (!GithubConstant.COMPARE_STATUS_AHEAD.equals(changes.status())
                && !GithubConstant.COMPARE_STATUS_DIVERGED.equals(changes.status()))
                || !changes.complete() || changes.files() == null) {
            return List.of();
        }
        List<String> changedPaths = new ArrayList<>();
        // Look at every file the head changes.
        for (GithubPullRequestFilePayload file : changes.files()) {
            // A file that is unknown, or may be renamed from an unknown path, leaves the whole list unknown.
            if (file == null || (file.previousFilename() == null && (file.status() == null
                    || GithubConstant.FILE_STATUS_RENAMED.equalsIgnoreCase(file.status())))) {
                return List.of();
            }
            changedPaths.add(file.filename());
            // A renamed file leaves its old path, so that path is judged as well.
            if (file.previousFilename() != null) {
                changedPaths.add(file.previousFilename());
            }
        }
        return changedPaths;
    }

    private AgentReviewFolderState decideFolderState(boolean comparisonNeeded, GithubComparisonPayload changes,
                                                     boolean everyPathInside) {
        // Nothing is known about a head whose comparison GitHub did not give.
        if (comparisonNeeded && changes == null) {
            return AgentReviewFolderState.UNREAD;
        }
        // Updating the branch does not help a head with a path outside, so this comes before a head that is behind.
        if (!everyPathInside) {
            return AgentReviewFolderState.OUTSIDE;
        }
        // A head that lacks commits of the default branch can undo files its list does not show.
        if (changes != null && GithubConstant.COMPARE_STATUS_DIVERGED.equals(changes.status())) {
            return AgentReviewFolderState.BEHIND;
        }
        return AgentReviewFolderState.INSIDE;
    }

    private List<String> findPlannedPaths(AgentReviewRepositoryInternal listed, UUID organizationId,
                                          String repository, UUID planVersionId) {
        // Without a folder the scope makes no difference, so the plan is not read.
        if (listed == null || listed.folder() == null) {
            return List.of();
        }
        AgentPlanVersion plan = agentPlanVersionRepository.findByPlanVersionId(planVersionId).orElse(null);
        // The read is not limited to an organization, and a ticket's plan can change repository between versions.
        if (plan == null || plan.getOrganizationId() == null || !plan.getOrganizationId().equals(organizationId)
                || !repository.equalsIgnoreCase(plan.getRepositoryFullName()) || plan.getFileScope() == null) {
            return List.of();
        }
        AgentTicketView ticket = agentTicketReader.findLive(organizationId, plan.getTicketId()).orElse(null);
        // A deleted ticket, a drill or an incident with a playbook has no pull request whose files show the change.
        if (ticket == null || ticket.withoutPullRequest()) {
            return List.of();
        }
        return Arrays.asList(plan.getFileScope());
    }

    private boolean isEveryPathInside(AgentReviewRepositoryInternal listed, List<String> paths, boolean folderAllowed) {
        // A repository that is not listed is refused, whatever its paths are.
        if (listed == null) {
            return false;
        }
        // An entry without a folder covers the whole repository.
        if (listed.folder() == null) {
            return true;
        }
        // Look at every path until one is outside.
        for (String path : paths) {
            // A path that is missing or not in normal form is outside as well.
            if (!RepositoryPathUtil.isFolderOrInside(path, listed.folder())
                    || (!folderAllowed && !RepositoryPathUtil.isInsideFolder(path, listed.folder()))) {
                return false;
            }
        }
        // Without a single path nothing shows that the work stays inside.
        return !paths.isEmpty();
    }

    private void refuseWhenOutside(boolean insideFolder, String refusal, Object... refusedObject) {
        // What is not inside the folder is a person's to decide.
        if (!insideFolder) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, refusal, refusedObject);
            throw new ValidationException(ExceptionDomainSkillsError.AGW_REVIEW_OUTSIDE_FOLDER);
        }
    }
}
