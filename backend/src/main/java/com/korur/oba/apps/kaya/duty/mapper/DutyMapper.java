package com.korur.oba.apps.kaya.duty.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;

/**
 * Purpose:
 * Maps a duty to what a client receives, with the people, the agent and the repository it refers to by name.
 *
 * Bigger picture:
 * A duty holds plain ids of other domains, so the names are read here through the services of those domains, within
 * the duty's own organization. Called only inside a transaction.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Component
@RequiredArgsConstructor
public class DutyMapper {

    private final KayaUserQueryService kayaUserQueryService;
    private final RepositoryQueryService repositoryQueryService;

    /**
     * Purpose:
     * Maps a duty to its detail page, with the agent, the named person, the approver and the repository by name.
     *
     * Bigger picture:
     * The three users are read in one lookup and the repository in another. A user who left and an archived
     * repository keep their name; an id the organization does not know gives a reference with a null name.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param duty the duty
     * @return the duty's detail page
     */
    public DutyDetailResponse toDetailResponse(Duty duty) {
        // The agent, the named person and the approver in one lookup; one who left still answers for the duty by name
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(duty.getOrganizationId(),
                List.of(duty.getAgentUserId(), duty.getNamedUserId(), duty.getApproverUserId()));

        // The repository the runs work in, an archived one included
        Map<UUID, String> repositoryNames = findRepositoryNames(duty.getOrganizationId(), duty.getRepositoryId());

        return DutyDetailResponse.builder()
                .id(duty.getId())
                .name(duty.getName())
                .goal(duty.getGoal())
                .workflowName(duty.getWorkflowName())
                .maxRunsPerDay(duty.getMaxRunsPerDay())
                .version(duty.getVersion())
                .status(duty.getStatus())
                .agent(buildReference(duty.getAgentUserId(), userNames))
                .namedUser(buildReference(duty.getNamedUserId(), userNames))
                .approver(buildReference(duty.getApproverUserId(), userNames))
                .repository(buildReference(duty.getRepositoryId(), repositoryNames))
                .startTime(duty.getStartTime())
                .createdAt(duty.getCreatedAt())
                .updatedAt(duty.getUpdatedAt())
                .build();
    }

    private Map<UUID, String> findRepositoryNames(UUID organizationId, UUID repositoryId) {
        Map<UUID, String> repositoryNames = new HashMap<>();
        // Note the name of the repository found; one the organization does not have leaves the names empty.
        for (Repository repository : repositoryQueryService.getEntitiesByIds(organizationId, List.of(repositoryId))) {
            repositoryNames.put(repository.getId(), repository.getName());
        }
        return repositoryNames;
    }

    private DutyReferenceResponse buildReference(UUID id, Map<UUID, String> names) {
        return DutyReferenceResponse.builder()
                .id(id)
                .name(names.get(id))
                .build();
    }
}
