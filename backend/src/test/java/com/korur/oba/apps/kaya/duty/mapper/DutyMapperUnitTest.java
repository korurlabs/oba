package com.korur.oba.apps.kaya.duty.mapper;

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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;

/**
 * Purpose:
 * Proves that a duty is shown with every field, and with the people, the agent and the repository it names.
 *
 * Bigger picture:
 * Every field of the sample duty has its own value, so a field that is left out or mixed up fails here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Showing a duty")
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
    private KayaUserQueryService kayaUserQueryService;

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
            when(kayaUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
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
            when(kayaUserQueryService.getDisplayNamesIncludingDeleted(any(), any()))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example"));

            // Act: the duty is shown.
            DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);

            // Assert
            // The person is named as the named person and as the approver.
            assertThat(dutyDetail.namedUser()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            assertThat(dutyDetail.approver()).isEqualTo(new DutyReferenceResponse(namedUserId, "Ada Example"));
            // The people and the repository were each looked up once.
            verify(kayaUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
        }

        @Test
        @DisplayName("A user or repository the organization does not know keeps its id and has no name")
        void unknownUserAndRepository_keepTheIdWithoutAName() {
            // Arrange
            // A duty whose approver and repository the organization does not know.
            Duty duty = aDutyApprovedBy(approverUserId);
            when(kayaUserQueryService.getDisplayNamesIncludingDeleted(any(), any()))
                    .thenReturn(Map.of(agentUserId, "Sample Agent", namedUserId, "Ada Example"));
            when(repositoryQueryService.getEntitiesByIds(any(), any())).thenReturn(List.of());

            // Act: the duty is shown.
            DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);

            // Assert: both references carry the id and a null name.
            assertThat(dutyDetail.approver()).isEqualTo(new DutyReferenceResponse(approverUserId, null));
            assertThat(dutyDetail.repository()).isEqualTo(new DutyReferenceResponse(repositoryId, null));
        }
    }
}
