package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.internal.FileScopeOverlapInternal;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;

/**
 * Finds another ticket whose build works on the files an approved plan names, so two builds never
 * change the same files at once and leave a person to resolve the conflict at review.
 *
 * A ticket builds while it has a QUEUED or RUNNING BUILD run or an open pull request, whose later
 * pushes change the same files. Two file scope entries overlap when they are equal or one is a directory
 * prefix of the other, compared by whole path segments, so "src/app" covers "src/app/Main.java" and
 * not "src/application.yml". An empty scope, the plan of a drill that changes no file, shares no entry
 * with any scope, so its build neither waits for another ticket nor holds one back.
 */
@Component
@RequiredArgsConstructor
public class FileScopeOverlap {

    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentRunRepository agentRunRepository;
    private final AgentPullRequestRepository agentPullRequestRepository;

    /**
     * Finds the first ticket, oldest build first, that builds in the plan's repository on a file the plan
     * names.
     *
     * @param plan the approved plan
     * @return the ticket and the plan's entries it shares, empty when none
     */
    public Optional<FileScopeOverlapInternal> findOverlap(AgentPlanVersion plan) {
        List<AgentPlanVersion> building = agentPlanVersionRepository.findPlansInBuild(plan.getOrganizationId(), plan.getTicketId(),
                plan.getRepositoryFullName(), AgentRunKind.BUILD, AgentRunConstant.OPEN_STATES,
                AgentPullRequestState.OPEN);
        for (AgentPlanVersion other : building) {
            List<String> shared = sharedPaths(plan.getFileScope(), other.getFileScope());
            if (!shared.isEmpty()) {
                return Optional.of(new FileScopeOverlapInternal(other.getTicketId(), shared));
            }
        }
        return Optional.empty();
    }

    /**
     * Tells whether a ticket still builds, so a run that waits for it keeps waiting.
     *
     * @param ticketId the ticket waited for
     * @return true while it has an open BUILD run or an open pull request
     */
    public boolean isBuilding(UUID ticketId) {
        // A queued or running BUILD run is about to change the files, and an open pull request still changes
        // them with every push until it is merged or closed; either one keeps the waiting run waiting. A PLAN
        // run, which only writes a plan, does not count.
        return agentRunRepository.existsByTicketIdAndKindAndStateIn(ticketId, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES)
                || agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN)
                .isPresent();
    }

    /**
     * Lists the entries of a scope that overlap an entry of the other scope, in the scope's order.
     *
     * @param scope      the file scope of the approved plan
     * @param otherScope the file scope of the other ticket's plan
     * @return the shared entries, empty when none
     */
    public static List<String> sharedPaths(String[] scope, String[] otherScope) {
        List<String> shared = new ArrayList<>();
        if (scope == null || otherScope == null) {
            return shared;
        }
        for (String path : scope) {
            for (String otherPath : otherScope) {
                if (overlaps(path, otherPath) && !shared.contains(path)) {
                    shared.add(path);
                }
            }
        }
        return shared;
    }

    /**
     * Tells whether two entries are equal or one is a directory prefix of the other by whole segments. A
     * trailing slash only marks a directory and does not change the comparison.
     */
    static boolean overlaps(String path, String otherPath) {
        String first = withoutTrailingSeparator(path);
        String second = withoutTrailingSeparator(otherPath);
        if (first.isEmpty() || second.isEmpty()) {
            return false;
        }
        return first.equals(second)
                || second.startsWith(first + AgentRunConstant.PATH_SEPARATOR)
                || first.startsWith(second + AgentRunConstant.PATH_SEPARATOR);
    }

    private static String withoutTrailingSeparator(String path) {
        String trimmed = path == null ? "" : path.trim();
        while (trimmed.endsWith(AgentRunConstant.PATH_SEPARATOR)) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
