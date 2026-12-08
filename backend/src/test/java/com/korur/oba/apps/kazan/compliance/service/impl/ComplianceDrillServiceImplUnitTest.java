package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDrillMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDrillRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceDrillValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the write rules of the drill service over a real mapper: the key joins the prefix in force with the counter's
 * number, a refused create takes no number, an update must be based on the stored version and a delete is soft.
 *
 * Bigger picture:
 * The drill key is what admins cite in runs and evidence, so it must be unique and never burnt by a refused request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing compliance drills")
class ComplianceDrillServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The drill the update and delete act on.
    private final UUID drillId = UUID.randomUUID();

    // The risk, playbook, control and people the drill names.
    private final UUID riskId = UUID.randomUUID();
    private final UUID playbookId = UUID.randomUUID();
    private final UUID controlId = UUID.randomUUID();
    private final UUID assigneeId = UUID.randomUUID();
    private final UUID reviewerId = UUID.randomUUID();

    // Saves and deletes the drills.
    @Mock
    private ComplianceDrillRepository drillRepository;

    // Checks the drill and every item it names.
    @Mock
    private ComplianceDrillValidator drillValidator;

    // Builds the answer of a write; its output is not what these tests check.
    @Mock
    private ComplianceDrillQueryService drillQueryService;

    // Hands out the drill numbers of the key sequence.
    @Mock
    private KeySequenceService keySequenceService;

    // Answers the drill key prefix in force.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private ComplianceDrillServiceImpl service;

    // The admin who writes.
    private User admin;

    @BeforeEach
    void setUp() {
        service = new ComplianceDrillServiceImpl(drillRepository, new ComplianceDrillMapperImpl(), drillValidator,
                drillQueryService, keySequenceService, keySequenceQueryService, loggingService);
        admin = User.builder().id(UUID.randomUUID()).build();
    }

    private List<ComplianceDrillObjective> oneObjective() {
        List<ComplianceDrillObjective> objectives = new ArrayList<>();
        objectives.add(new ComplianceDrillObjective(" Restore within an hour ", controlId));
        return objectives;
    }

    private ComplianceDrillCreateRequest aCreateRequest() {
        return new ComplianceDrillCreateRequest(" Restore the ledger ", ComplianceDrillType.BACKUP_RESTORE,
                " Ledger lost ", riskId, playbookId, oneObjective(), assigneeId, reviewerId, 3,
                LocalDate.of(2027, 1, 15));
    }

    private void theSaveAnswersTheSavedDrill() {
        when(drillRepository.saveAndFlush(any(ComplianceDrill.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private ComplianceDrill aStoredDrillAtVersion(long version) {
        ComplianceDrill storedDrill = ComplianceDrill.builder().id(drillId).organizationId(organizationId).number(1)
                .key("KDRL-01").title("Old").type(ComplianceDrillType.CHAOS_ENGINEERING).riskId(riskId)
                .playbookId(playbookId).objectives(oneObjective()).assigneeId(assigneeId).reviewerId(reviewerId)
                .intervalMonths(6).nextDueOn(LocalDate.of(2027, 3, 1)).version(version).build();
        when(drillValidator.ensureDrillExists(organizationId, drillId)).thenReturn(storedDrill);
        return storedDrill;
    }

    @Nested
    @DisplayName("Creating a drill")
    class CreateDrill {

        @Test
        @DisplayName("The first drill is keyed KDRL-01 and stored with stripped texts for the organization")
        void firstDrill_isKeyedWithThePrefixAndTwoDigits() {
            // Arrange: the counter hands out 1 and the prefix in force is KDRL.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.DRILL)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.DRILL)).thenReturn("KDRL");
            theSaveAnswersTheSavedDrill();

            // Act: an admin creates the drill.
            service.createDrill(admin, organizationId, aCreateRequest());

            // Assert: the stored row carries the key, the number, the organization, the author and stripped texts.
            ArgumentCaptor<ComplianceDrill> saved = ArgumentCaptor.forClass(ComplianceDrill.class);
            verify(drillRepository).saveAndFlush(saved.capture());
            ComplianceDrill drill = saved.getValue();
            assertThat(drill.getKey()).isEqualTo("KDRL-01");
            assertThat(drill.getNumber()).isEqualTo(1);
            assertThat(drill.getOrganizationId()).isEqualTo(organizationId);
            assertThat(drill.getCreatedById()).isEqualTo(admin.getId());
            assertThat(drill.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(drill.getTitle()).isEqualTo("Restore the ledger");
            assertThat(drill.getScenario()).isEqualTo("Ledger lost");
            assertThat(drill.getType()).isEqualTo(ComplianceDrillType.BACKUP_RESTORE);
            assertThat(drill.getObjectives())
                    .containsExactly(new ComplianceDrillObjective("Restore within an hour", controlId));
            assertThat(drill.getIntervalMonths()).isEqualTo(3);
            assertThat(drill.getNextDueOn()).isEqualTo(LocalDate.of(2027, 1, 15));
        }

        @Test
        @DisplayName("Every reference is checked before the number is taken")
        void everyReference_isChecked() {
            // Arrange: the counter hands out 7.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.DRILL)).thenReturn(7);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.DRILL)).thenReturn("KDRL");
            theSaveAnswersTheSavedDrill();

            // Act: an admin creates the drill.
            service.createDrill(admin, organizationId, aCreateRequest());

            // Assert: the risk, playbook, controls, assignee and reviewer were all checked.
            verify(drillValidator).ensureRiskUsable(organizationId, riskId);
            verify(drillValidator).ensurePlaybookUsable(organizationId, playbookId);
            verify(drillValidator).ensureObjectiveControlsExist(organizationId,
                    List.of(new ComplianceDrillObjective("Restore within an hour", controlId)));
            verify(drillValidator).ensureAssigneeFireable(organizationId, assigneeId);
            verify(drillValidator).ensureReviewerActivePerson(organizationId, reviewerId);
        }

        @Test
        @DisplayName("A refused create takes no number and stores nothing")
        void refusedCreate_takesNoNumber() {
            // Arrange: the assignee cannot be fired.
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_DRILL_ASSIGNEE_NOT_FIREABLE,
                    Map.of("assigneeId", assigneeId)))
                    .when(drillValidator).ensureAssigneeFireable(organizationId, assigneeId);

            // Act and Assert: the create is refused.
            assertThatThrownBy(() -> service.createDrill(admin, organizationId, aCreateRequest()))
                    .isInstanceOf(ValidationException.class);

            // Assert: no number was taken and no row was written.
            verifyNoInteractions(keySequenceService, keySequenceQueryService);
            verify(drillRepository, never()).saveAndFlush(any(ComplianceDrill.class));
        }

        @Test
        @DisplayName("A saved prefix is read after the DRILL number is claimed and keys the drill")
        void savedPrefix_isReadAfterTheClaimAndKeysTheDrill() {
            // Arrange: the organization saved DR as its drill prefix, and its sequence hands out 3.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.DRILL)).thenReturn(3);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.DRILL)).thenReturn("DR");
            theSaveAnswersTheSavedDrill();

            // Act: an admin creates the drill.
            service.createDrill(admin, organizationId, aCreateRequest());

            // Assert: the references are checked, then the number is claimed, then the prefix read; the key is DR-03.
            InOrder order = inOrder(drillValidator, keySequenceService, keySequenceQueryService, drillRepository);
            order.verify(drillValidator).ensureReviewerActivePerson(organizationId, reviewerId);
            order.verify(keySequenceService).nextNumber(organizationId, KeySequenceKind.DRILL);
            order.verify(keySequenceQueryService).getPrefix(organizationId, KeySequenceKind.DRILL);
            ArgumentCaptor<ComplianceDrill> saved = ArgumentCaptor.forClass(ComplianceDrill.class);
            order.verify(drillRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("DR-03");
        }
    }

    @Nested
    @DisplayName("Updating a drill")
    class UpdateDrill {

        @Test
        @DisplayName("An update based on the stored version replaces the content and records the editor")
        void storedVersion_replacesTheContentAndRecordsTheEditor() {
            // Arrange: the drill is stored at version 2 and the client read version 2.
            ComplianceDrill storedDrill = aStoredDrillAtVersion(2);
            theSaveAnswersTheSavedDrill();
            ComplianceDrillUpdateRequest request = new ComplianceDrillUpdateRequest(" New title ",
                    ComplianceDrillType.DISASTER_RECOVERY, " Region down ", riskId, playbookId, oneObjective(),
                    assigneeId, reviewerId, null, null, 2);

            // Act: an admin saves the drill.
            service.updateDrill(admin, organizationId, drillId, request);

            // Assert: the new content is stored, the schedule cleared, the key kept and the editor recorded.
            verify(drillRepository).saveAndFlush(storedDrill);
            assertThat(storedDrill.getTitle()).isEqualTo("New title");
            assertThat(storedDrill.getScenario()).isEqualTo("Region down");
            assertThat(storedDrill.getType()).isEqualTo(ComplianceDrillType.DISASTER_RECOVERY);
            assertThat(storedDrill.getIntervalMonths()).isNull();
            assertThat(storedDrill.getNextDueOn()).isNull();
            assertThat(storedDrill.getKey()).isEqualTo("KDRL-01");
            assertThat(storedDrill.getUpdatedById()).isEqualTo(admin.getId());
            verify(drillValidator).ensureReviewerActivePerson(organizationId, reviewerId);
        }

        @Test
        @DisplayName("An update based on an older version is refused and stores nothing")
        void olderVersion_isRefusedAndStoresNothing() {
            // Arrange: someone saved the drill after the client read version 1.
            ComplianceDrill storedDrill = aStoredDrillAtVersion(2);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_DRILL_VERSION_OUTDATED,
                    Map.of("version", 2L)))
                    .when(drillValidator).ensureVersion(organizationId, storedDrill, 1L);
            ComplianceDrillUpdateRequest request = new ComplianceDrillUpdateRequest("New title",
                    ComplianceDrillType.DISASTER_RECOVERY, "Region down", riskId, playbookId, oneObjective(),
                    assigneeId, reviewerId, 6, null, 1);

            // Act and Assert: the update is refused as a conflict.
            assertThatThrownBy(() -> service.updateDrill(admin, organizationId, drillId, request))
                    .isInstanceOf(ConflictException.class);

            // Assert: the stored drill is untouched and nothing was written.
            assertThat(storedDrill.getTitle()).isEqualTo("Old");
            verify(drillRepository, never()).saveAndFlush(any(ComplianceDrill.class));
        }
    }

    @Nested
    @DisplayName("Deleting a drill")
    class DeleteDrill {

        @Test
        @DisplayName("A drill of the organization is soft deleted, keeping its number and key")
        void drillOfTheOrganization_isSoftDeleted() {
            // Arrange: the drill is stored for the organization.
            aStoredDrillAtVersion(4);

            // Act: an admin deletes the drill.
            service.deleteDrill(admin, organizationId, drillId);

            // Assert: the row was marked deleted, not removed or saved.
            verify(drillRepository).deleteByIdWithoutRelations(drillId);
            verify(drillValidator, never()).ensureVersion(any(), any(), anyLong());
        }
    }
}
