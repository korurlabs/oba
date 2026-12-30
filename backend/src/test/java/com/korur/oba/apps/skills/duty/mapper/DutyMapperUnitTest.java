package com.korur.oba.apps.skills.duty.mapper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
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
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;

/**
 * Purpose:
 * Proves that a duty is shown, alone or as a row of the list, with the people, the agent and the repository it names,
 * that a new duty is created from what a person chose, and that a change replaces only what a person may set.
 *
 * Bigger picture:
 * Every field of the sample duty has its own value, so a field that is left out or mixed up fails here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Showing, creating and changing a duty")
class DutyMapperUnitTest {

    private static final LocalTime START_TIME = LocalTime.of(6, 30);
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-02T09:30:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();
    private final UUID namedUserId = UUID.randomUUID();
    private final UUID approverUserId = UUID.randomUUID();
    private final UUID repositoryId = UUID.randomUUID();

    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    @Mock
    private RepositoryQueryService repositoryQueryService;

    @InjectMocks
    private DutyMapper dutyMapper;

    // An active duty with every field set, approved by the given person.
    private Duty aDutyApprovedBy(UUID approverId) {
        return Duty.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .name("Sample duty")
                .goal("Sample goal")
                .workflowName("sample-workflow")
                .maxRunsPerDay(3)
                .maxTicketStartsPerWeek(12)
                .agentUserId(agentUserId)
                .namedUserId(namedUserId)
                .approverUserId(approverId)
                .repositoryId(repositoryId)
                .version(7)
                .status(DutyStatus.ACTIVE)
                .startTime(START_TIME)
                .createdAt(CREATED_AT)
                .updatedAt(UPDATED_AT)
                .build();
    }

    // The repository the duty names, as its own domain returns it.
    private Repository aRepository() {
        return Repository.builder().id(repositoryId).organizationId(organizationId).name("village").build();
    }

    @Nested
    @DisplayName("Showing the detail page of a duty")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field comes from the duty, and the agent, both people and the repository are named")
        void dutyWithEveryField_carriesEveryFieldAndTheFourNames() {
            // Arrange
            // A duty whose agent, named person and approver are three different users.
            Duty duty = aDutyApprovedBy(approverUserId);
            // The organization knows all three users and the repository.
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                    List.of(agentUserId, namedUserId, approverUserId)))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example",
                            approverUserId, "Ben Example"));
            when(repositoryQueryService.getEntitiesByIds(organizationId, List.of(repositoryId)))
                    .thenReturn(List.of(aRepository()));

            // Act: the duty is shown.
            DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);

            // Assert
            // The attributes and the status are those of the duty.
            assertThat(dutyDetail.id()).isEqualTo(duty.getId());
            assertThat(dutyDetail.name()).isEqualTo("Sample duty");
            assertThat(dutyDetail.goal()).isEqualTo("Sample goal");
            assertThat(dutyDetail.workflowName()).isEqualTo("sample-workflow");
            assertThat(dutyDetail.maxRunsPerDay()).isEqualTo(3);
            assertThat(dutyDetail.maxTicketStartsPerWeek()).isEqualTo(12);
            assertThat(dutyDetail.version()).isEqualTo(7);
            assertThat(dutyDetail.status()).isEqualTo(DutyStatus.ACTIVE);
            // Each reference carries its own id and name.
            assertThat(dutyDetail.agent()).isEqualTo(new DutyReferenceResponse(agentUserId, "Sample Agent"));
            assertThat(dutyDetail.namedUser()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            assertThat(dutyDetail.approver()).isEqualTo(new DutyReferenceResponse(approverUserId, "Ben Example"));
            assertThat(dutyDetail.repository()).isEqualTo(new DutyReferenceResponse(repositoryId, "village"));
            // The times are those of the duty.
            assertThat(dutyDetail.startTime()).isEqualTo(START_TIME);
            assertThat(dutyDetail.createdAt()).isEqualTo(CREATED_AT);
            assertThat(dutyDetail.updatedAt()).isEqualTo(UPDATED_AT);
        }

        @Test
        @DisplayName("A named person who is also the approver is named in both places, with one lookup of people")
        void namedPersonIsAlsoTheApprover_isNamedTwiceWithOneLookup() {
            // Arrange
            // A duty approved by the person who is told when it needs attention.
            Duty duty = aDutyApprovedBy(namedUserId);
            // The organization knows the agent and that person.
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(any(), any()))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example"));

            // Act: the duty is shown.
            DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);

            // Assert
            // The person is named as the named person and as the approver.
            assertThat(dutyDetail.namedUser()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            assertThat(dutyDetail.approver()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            // The people and the repository were each looked up once.
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
        }

        @Test
        @DisplayName("A user or repository the organization does not know keeps its id and has no name")
        void unknownUserAndRepository_keepTheIdWithoutAName() {
            // Arrange
            // A duty whose approver and repository the organization does not know.
            Duty duty = aDutyApprovedBy(approverUserId);
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(any(), any()))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example"));
            when(repositoryQueryService.getEntitiesByIds(any(), any())).thenReturn(List.of());

            // Act: the duty is shown.
            DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);

            // Assert: both references carry the id and a null name.
            assertThat(dutyDetail.approver()).isEqualTo(new DutyReferenceResponse(approverUserId, null));
            assertThat(dutyDetail.repository()).isEqualTo(new DutyReferenceResponse(repositoryId, null));
        }
    }

    @Nested
    @DisplayName("Showing the duties of a page as rows of the list")
    class ToListResponses {

        @Test
        @DisplayName("Every field of a row comes from its duty, and the agent, both people and the repository are named")
        void dutyWithEveryField_carriesEveryFieldAndTheFourNames() {
            // Arrange
            // A duty whose agent, named person and approver are three different users.
            Duty duty = aDutyApprovedBy(approverUserId);
            // The organization knows all three users and the repository.
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                    Set.of(agentUserId, namedUserId, approverUserId)))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example",
                            approverUserId, "Ben Example"));
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(repositoryId)))
                    .thenReturn(List.of(aRepository()));

            // Act: the page is shown.
            List<DutyListResponse> rows = dutyMapper.toListResponses(organizationId, List.of(duty));

            // Assert
            // The duty gives one row.
            assertThat(rows).hasSize(1);
            DutyListResponse row = rows.get(0);
            // The attributes and the status are those of the duty.
            assertThat(row.id()).isEqualTo(duty.getId());
            assertThat(row.name()).isEqualTo("Sample duty");
            assertThat(row.workflowName()).isEqualTo("sample-workflow");
            assertThat(row.maxRunsPerDay()).isEqualTo(3);
            assertThat(row.maxTicketStartsPerWeek()).isEqualTo(12);
            assertThat(row.status()).isEqualTo(DutyStatus.ACTIVE);
            // Each reference carries its own id and name.
            assertThat(row.agent()).isEqualTo(new DutyReferenceResponse(agentUserId, "Sample Agent"));
            assertThat(row.namedUser()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            assertThat(row.approver()).isEqualTo(new DutyReferenceResponse(approverUserId, "Ben Example"));
            assertThat(row.repository()).isEqualTo(new DutyReferenceResponse(repositoryId, "village"));
            // The times are those of the duty.
            assertThat(row.startTime()).isEqualTo(START_TIME);
            assertThat(row.createdAt()).isEqualTo(CREATED_AT);
            assertThat(row.updatedAt()).isEqualTo(UPDATED_AT);
        }

        @Test
        @DisplayName("Duties keep their order, with one lookup of all people and one of all repositories")
        void twoDuties_keepTheOrderWithOneLookupEach() {
            // Arrange
            // Two duties that share no user and no repository.
            Duty first = aDutyApprovedBy(approverUserId);
            Duty second = aDutyApprovedBy(UUID.randomUUID());
            second.setAgentUserId(UUID.randomUUID());
            second.setNamedUserId(UUID.randomUUID());
            second.setRepositoryId(UUID.randomUUID());

            // Act: the page is shown.
            List<DutyListResponse> rows = dutyMapper.toListResponses(organizationId, List.of(first, second));

            // Assert
            // The rows come in the order of the duties.
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).id()).isEqualTo(first.getId());
            assertThat(rows.get(1).id()).isEqualTo(second.getId());
            // The users of both duties were asked for at once, and so were both repositories.
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(organizationId,
                    Set.of(agentUserId, namedUserId, approverUserId, second.getAgentUserId(),
                            second.getNamedUserId(), second.getApproverUserId()));
            verify(repositoryQueryService, times(1)).getEntitiesByIds(organizationId,
                    Set.of(repositoryId, second.getRepositoryId()));
        }

        @Test
        @DisplayName("A person and a repository that two duties share are looked up once and named on both rows")
        void twoDutiesSharingAPersonAndARepository_nameThemOnBothRowsWithOneLookupEach() {
            // Arrange
            // Two duties with the same named person and repository, each with its own agent and approver.
            Duty first = aDutyApprovedBy(approverUserId);
            Duty second = aDutyApprovedBy(UUID.randomUUID());
            second.setAgentUserId(UUID.randomUUID());
            // The organization knows the shared person and the shared repository.
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(any(), any()))
                    .thenReturn(Map.of(namedUserId, "Ada Example"));
            when(repositoryQueryService.getEntitiesByIds(any(), any())).thenReturn(List.of(aRepository()));

            // Act: the page is shown.
            List<DutyListResponse> rows = dutyMapper.toListResponses(organizationId, List.of(first, second));

            // Assert
            // Both rows name the shared person and the shared repository.
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).namedUser()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            assertThat(rows.get(1).namedUser()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            assertThat(rows.get(0).repository()).isEqualTo(new DutyReferenceResponse(repositoryId, "village"));
            assertThat(rows.get(1).repository()).isEqualTo(new DutyReferenceResponse(repositoryId, "village"));
            // The people and the repositories were each looked up once, with every id asked for once.
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            verify(skillsUserQueryService).getDisplayNamesIncludingDeleted(organizationId,
                    Set.of(agentUserId, namedUserId, approverUserId, second.getAgentUserId(),
                            second.getApproverUserId()));
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
            verify(repositoryQueryService).getEntitiesByIds(organizationId, Set.of(repositoryId));
        }

        @Test
        @DisplayName("A user or repository the organization does not know keeps its id and has no name")
        void unknownUserAndRepository_keepTheIdWithoutAName() {
            // Arrange
            // A duty whose approver and repository the organization does not know.
            Duty duty = aDutyApprovedBy(approverUserId);
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(any(), any()))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example"));
            when(repositoryQueryService.getEntitiesByIds(any(), any())).thenReturn(List.of());

            // Act: the page is shown.
            List<DutyListResponse> rows = dutyMapper.toListResponses(organizationId, List.of(duty));

            // Assert: both references carry the id and a null name.
            assertThat(rows.get(0).approver()).isEqualTo(new DutyReferenceResponse(approverUserId, null));
            assertThat(rows.get(0).repository()).isEqualTo(new DutyReferenceResponse(repositoryId, null));
        }

        @Test
        @DisplayName("A page without duties has no rows")
        void noDuties_givesNoRows() {
            // Act: an empty page is shown.
            List<DutyListResponse> rows = dutyMapper.toListResponses(organizationId, List.of());

            // Assert: there is nothing to list.
            assertThat(rows).isEmpty();
        }
    }

    @Nested
    @DisplayName("Building a new duty from a request")
    class ToEntity {

        // Every field chosen, with an em space, a normal space and a line break around the texts.
        private final DutyCreateRequest request = new DutyCreateRequest("\u2003New duty ", " New\ngoal\n",
                "new-workflow", 4, 13, agentUserId, namedUserId, repositoryId, "23:45");

        @Test
        @DisplayName("A new duty holds everything the person chose, and the texts lose the spaces around them")
        void requestWithEveryField_carriesEveryFieldAndStripsTheTexts() {
            // Act: the duty is built for the organization.
            Duty duty = dutyMapper.toEntity(organizationId, request);

            // Assert
            // The texts are stripped; the line break inside the goal stays.
            assertThat(duty.getName()).isEqualTo("New duty");
            assertThat(duty.getGoal()).isEqualTo("New\ngoal");
            // Every other field holds the requested value.
            assertThat(duty.getWorkflowName()).isEqualTo("new-workflow");
            assertThat(duty.getMaxRunsPerDay()).isEqualTo(4);
            assertThat(duty.getMaxTicketStartsPerWeek()).isEqualTo(13);
            assertThat(duty.getAgentUserId()).isEqualTo(agentUserId);
            assertThat(duty.getNamedUserId()).isEqualTo(namedUserId);
            assertThat(duty.getRepositoryId()).isEqualTo(repositoryId);
            assertThat(duty.getStartTime()).isEqualTo(LocalTime.of(23, 45));
        }

        @Test
        @DisplayName("A new duty belongs to the organization, is stopped, and has no approver and no id yet")
        void anyRequest_buildsAStoppedDutyWithoutApproverAndId() {
            // Act: the duty is built for the organization.
            Duty duty = dutyMapper.toEntity(organizationId, request);

            // Assert: only the organization and the status are set besides the choices.
            assertThat(duty.getOrganizationId()).isEqualTo(organizationId);
            assertThat(duty.getStatus()).isEqualTo(DutyStatus.STOPPED);
            assertThat(duty.getApproverUserId()).isNull();
            assertThat(duty.getId()).isNull();
        }
    }

    @Nested
    @DisplayName("Copying a requested change onto a duty")
    class UpdateEntity {

        private final UUID newAgentUserId = UUID.randomUUID();
        private final UUID newNamedUserId = UUID.randomUUID();
        private final UUID newRepositoryId = UUID.randomUUID();

        // A change of every field, with an em space, a normal space and a line break around the texts.
        private final DutyUpdateRequest change = new DutyUpdateRequest("\u2003Changed duty ", " Changed\ngoal\n",
                "changed-workflow", 9, 14, newAgentUserId, newNamedUserId, newRepositoryId, "23:45", 6);

        @Test
        @DisplayName("Everything a person may set is replaced, and the texts lose the spaces around them")
        void changeOfEveryField_replacesEveryFieldAndStripsTheTexts() {
            // Arrange: a stored duty with other values.
            Duty duty = aDutyApprovedBy(approverUserId);

            // Act: the change is copied onto the duty.
            dutyMapper.updateEntity(duty, change);

            // Assert
            // The texts are stripped; the line break inside the goal stays.
            assertThat(duty.getName()).isEqualTo("Changed duty");
            assertThat(duty.getGoal()).isEqualTo("Changed\ngoal");
            // Every other field holds the requested value.
            assertThat(duty.getWorkflowName()).isEqualTo("changed-workflow");
            assertThat(duty.getMaxRunsPerDay()).isEqualTo(9);
            assertThat(duty.getMaxTicketStartsPerWeek()).isEqualTo(14);
            assertThat(duty.getAgentUserId()).isEqualTo(newAgentUserId);
            assertThat(duty.getNamedUserId()).isEqualTo(newNamedUserId);
            assertThat(duty.getRepositoryId()).isEqualTo(newRepositoryId);
            assertThat(duty.getStartTime()).isEqualTo(LocalTime.of(23, 45));
        }

        @Test
        @DisplayName("The status, the approver, the version and the organization stay as they are")
        void changeOfEveryField_leavesWhatAClientMayNotChoose() {
            // Arrange: an active duty of the organization at version 7; the change names version 6.
            Duty duty = aDutyApprovedBy(approverUserId);

            // Act: the change is copied onto the duty.
            dutyMapper.updateEntity(duty, change);

            // Assert: none of the four was touched.
            assertThat(duty.getStatus()).isEqualTo(DutyStatus.ACTIVE);
            assertThat(duty.getApproverUserId()).isEqualTo(approverUserId);
            assertThat(duty.getVersion()).isEqualTo(7);
            assertThat(duty.getOrganizationId()).isEqualTo(organizationId);
        }
    }
}
