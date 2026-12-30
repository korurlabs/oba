package com.korur.oba.apps.skills.duty.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.skills.duty.dto.response.DutyListResponse;
import com.korur.oba.apps.skills.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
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
 * @updated 2026-12-29
 */
@Component
@RequiredArgsConstructor
public class DutyMapper {

    private final SkillsUserQueryService skillsUserQueryService;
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
     * @updated 2026-12-29
     * @param duty the duty
     * @return the duty's detail page
     */
    public DutyDetailResponse toDetailResponse(Duty duty) {
        // The agent, the named person and the approver in one lookup; one who left still answers for the duty by name
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(duty.getOrganizationId(),
                List.of(duty.getAgentUserId(), duty.getNamedUserId(), duty.getApproverUserId()));

        // The repository the runs work in, an archived one included
        Map<UUID, String> repositoryNames = findRepositoryNames(duty.getOrganizationId(),
                List.of(duty.getRepositoryId()));

        return DutyDetailResponse.builder()
                .id(duty.getId())
                .name(duty.getName())
                .goal(duty.getGoal())
                .workflowName(duty.getWorkflowName())
                .maxRunsPerDay(duty.getMaxRunsPerDay())
                .maxTicketStartsPerWeek(duty.getMaxTicketStartsPerWeek())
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
     * Maps the duties of a page to the rows of the list, in the given order, with the agent, the named person, the
     * approver and the repository of each by name.
     *
     * Bigger picture:
     * All users of the page are read in one lookup and all repositories in another, however many duties it holds. The
     * caller names the organization, because an empty page has no duty to read it from; {@link #toDetailResponse}
     * always has a duty and reads it there. A user who left and an archived repository keep their name; an id the
     * organization does not know gives a reference with a null name.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-29
     * @param organizationId the organization the duties belong to
     * @param duties         the duties of the page, in the order to keep; may be empty
     * @return one row per duty, in the same order
     */
    public List<DutyListResponse> toListResponses(UUID organizationId, List<Duty> duties) {
        // The agent, the named person and the approver of every duty, each user once
        Set<UUID> people = selectPeople(duties);

        // Their names in one lookup; one who left still answers for the duty by name
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, people);

        // The repository of every duty, each once
        Set<UUID> repositories = selectRepositories(duties);

        // Their names in one lookup, archived ones included
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, repositories);

        // One row per duty, in the given order
        return buildRows(duties, userNames, repositoryNames);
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
     * @updated 2026-12-29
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
                .maxTicketStartsPerWeek(request.maxTicketStartsPerWeek())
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
     * @updated 2026-12-29
     * @param duty    the stored duty, changed in place
     * @param request the full new state
     */
    public void updateEntity(Duty duty, DutyUpdateRequest request) {
        // The texts lose the spaces around them.
        duty.setName(TextUtil.strip(request.name()));
        duty.setGoal(TextUtil.strip(request.goal()));
        duty.setWorkflowName(request.workflowName());
        duty.setMaxRunsPerDay(request.maxRunsPerDay());
        duty.setMaxTicketStartsPerWeek(request.maxTicketStartsPerWeek());
        duty.setAgentUserId(request.agentUserId());
        duty.setNamedUserId(request.namedUserId());
        duty.setRepositoryId(request.repositoryId());
        // The start time arrives as HH:mm text and is a time of day in UTC, so no zone is converted.
        duty.setStartTime(LocalTime.parse(request.startTime()));
    }

    private Set<UUID> selectPeople(List<Duty> duties) {
        Set<UUID> people = new LinkedHashSet<>();
        // Every duty names an agent, a person and an approver; a user named more than once is looked up once.
        for (Duty duty : duties) {
            people.add(duty.getAgentUserId());
            people.add(duty.getNamedUserId());
            people.add(duty.getApproverUserId());
        }
        return people;
    }

    private Set<UUID> selectRepositories(List<Duty> duties) {
        Set<UUID> repositories = new LinkedHashSet<>();
        // Every duty works in one repository; one shared by several duties is looked up once.
        for (Duty duty : duties) {
            repositories.add(duty.getRepositoryId());
        }
        return repositories;
    }

    private Map<UUID, String> findRepositoryNames(UUID organizationId, Collection<UUID> repositories) {
        Map<UUID, String> repositoryNames = new HashMap<>();
        // Note the name of every repository found; one the organization does not have gets no entry.
        for (Repository repository : repositoryQueryService.getEntitiesByIds(organizationId, repositories)) {
            repositoryNames.put(repository.getId(), repository.getName());
        }
        return repositoryNames;
    }

    private List<DutyListResponse> buildRows(List<Duty> duties, Map<UUID, String> userNames,
                                             Map<UUID, String> repositoryNames) {
        List<DutyListResponse> rows = new ArrayList<>();
        // Describe every duty, in the order given; a name that was not found stays null.
        for (Duty duty : duties) {
            rows.add(DutyListResponse.builder()
                    .id(duty.getId())
                    .name(duty.getName())
                    .workflowName(duty.getWorkflowName())
                    .maxRunsPerDay(duty.getMaxRunsPerDay())
                    .maxTicketStartsPerWeek(duty.getMaxTicketStartsPerWeek())
                    .status(duty.getStatus())
                    .agent(DutyReferenceResponse.builder()
                            .id(duty.getAgentUserId())
                            .name(userNames.get(duty.getAgentUserId()))
                            .build())
                    .namedUser(DutyReferenceResponse.builder()
                            .id(duty.getNamedUserId())
                            .name(userNames.get(duty.getNamedUserId()))
                            .build())
                    .approver(DutyReferenceResponse.builder()
                            .id(duty.getApproverUserId())
                            .name(userNames.get(duty.getApproverUserId()))
                            .build())
                    .repository(DutyReferenceResponse.builder()
                            .id(duty.getRepositoryId())
                            .name(repositoryNames.get(duty.getRepositoryId()))
                            .build())
                    .startTime(duty.getStartTime())
                    .createdAt(duty.getCreatedAt())
                    .updatedAt(duty.getUpdatedAt())
                    .build());
        }
        return rows;
    }

    private DutyReferenceResponse buildReference(UUID id, Map<UUID, String> names) {
        return DutyReferenceResponse.builder()
                .id(id)
                .name(names.get(id))
                .build();
    }
}
