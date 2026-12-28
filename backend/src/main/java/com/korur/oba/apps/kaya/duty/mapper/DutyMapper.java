package com.korur.oba.apps.kaya.duty.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.kaya.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.dojo.util.TextUtil;

/**
 * Purpose:
 * Maps a duty to what a client receives, with the people, the agent and the repository it refers to by name, builds a
 * new duty from a request, and copies a requested change onto a duty.
 *
 * Bigger picture:
 * A duty holds plain ids of other domains, so the names are read here through the services of those domains, within
 * the duty's own organization. Called only inside a transaction.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-28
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

    /**
     * Purpose:
     * Builds a new duty of an organization from what a person chose for it.
     *
     * Bigger picture:
     * The status is not set here, so a new duty starts stopped. The approver is left empty for the caller to set before
     * the duty is stored, because a client may not choose who approved it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization that owns the duty
     * @param request        what the person chose
     * @return the new duty, not stored yet and without an approver
     */
    public Duty toEntity(UUID organizationId, DutyCreateRequest request) {
        return Duty.builder()
                .organizationId(organizationId)
                // The texts lose the spaces around them.
                .name(TextUtil.strip(request.name()))
                .goal(TextUtil.strip(request.goal()))
                .workflowName(request.workflowName())
                .maxRunsPerDay(request.maxRunsPerDay())
                .agentUserId(request.agentUserId())
                .namedUserId(request.namedUserId())
                .repositoryId(request.repositoryId())
                // The start time arrives as HH:mm text and is a time of day in UTC, so no zone is converted.
                .startTime(LocalTime.parse(request.startTime()))
                .build();
    }

    /**
     * Purpose:
     * Replaces everything a person may set on a duty with the requested state.
     *
     * Bigger picture:
     * The status, the approver, the organization and the version are left alone, because a client may not choose them.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param duty    the stored duty, changed in place
     * @param request the full new state
     */
    public void updateEntity(Duty duty, DutyUpdateRequest request) {
        // The texts lose the spaces around them.
        duty.setName(TextUtil.strip(request.name()));
        duty.setGoal(TextUtil.strip(request.goal()));
        duty.setWorkflowName(request.workflowName());
        duty.setMaxRunsPerDay(request.maxRunsPerDay());
        duty.setAgentUserId(request.agentUserId());
        duty.setNamedUserId(request.namedUserId());
        duty.setRepositoryId(request.repositoryId());
        // The start time arrives as HH:mm text and is a time of day in UTC, so no zone is converted.
        duty.setStartTime(LocalTime.parse(request.startTime()));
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
