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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.CompliancePlaybookStep;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePlaybookMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookQueryService;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePlaybookValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the write rules of the playbook service over a real mapper and validator: the key joins the prefix in force
 * with the counter's number, an update must be based on the stored version, and a playbook a vulnerability names is
 * never deleted.
 *
 * Bigger picture:
 * The key is what admins cite in drills and vulnerabilities, so it must be unique and stable; a delete that left a
 * vulnerability pointing at nothing would break its answer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing compliance playbooks")
class CompliancePlaybookServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The playbook the update and delete act on.
    private final UUID playbookId = UUID.randomUUID();

    // Saves and deletes the playbooks.
    @Mock
    private CompliancePlaybookRepository playbookRepository;

    // Builds the answer of a write; its output is not what these tests check.
    @Mock
    private CompliancePlaybookQueryService playbookQueryService;

    // Hands out the playbook numbers of the key sequence.
    @Mock
    private KeySequenceService keySequenceService;

    // Answers the playbook key prefix in force.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Names the drills that still exercise a playbook.
    @Mock
    private ComplianceDrillQueryService drillQueryService;

    // Names the vulnerabilities that still use a playbook.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private CompliancePlaybookServiceImpl service;

    // The admin who writes.
    private User admin;

    @BeforeEach
    void setUp() {
        CompliancePlaybookValidator validator = new CompliancePlaybookValidator(playbookRepository, loggingService);
        service = new CompliancePlaybookServiceImpl(playbookRepository, new CompliancePlaybookMapperImpl(), validator,
                playbookQueryService, keySequenceService, keySequenceQueryService, drillQueryService,
                vulnerabilityQueryService, loggingService);
        admin = User.builder().id(UUID.randomUUID()).build();
    }

    private static List<CompliancePlaybookStep> oneStep() {
        List<CompliancePlaybookStep> steps = new ArrayList<>();
        steps.add(new CompliancePlaybookStep(" Isolate ", " Cut the host off ", null, " Host offline "));
        return steps;
    }

    private void theSaveAnswersTheSavedPlaybook() {
        when(playbookRepository.saveAndFlush(any(CompliancePlaybook.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private CompliancePlaybook aStoredPlaybookAtVersion(long version) {
        CompliancePlaybook storedPlaybook = CompliancePlaybook.builder().id(playbookId).organizationId(organizationId)
                .number(1).key("KPBK-01").title("Old").steps(oneStep()).version(version).build();
        when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                .thenReturn(Optional.of(storedPlaybook));
        return storedPlaybook;
    }

    private static String codeOf(Throwable exception) {
        return ((ApplicationException) exception).getErrorCode();
    }

    @Nested
    @DisplayName("Creating a playbook")
    class CreatePlaybook {

        @Test
        @DisplayName("The first playbook is keyed KPBK-01 and stored with stripped texts for the organization")
        void firstPlaybook_isKeyedWithThePrefixAndTwoDigits() {
            // Arrange: the counter hands out 1 and the prefix in force is KPBK.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn("KPBK");
            theSaveAnswersTheSavedPlaybook();
            CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest(" Ransomware ", "  ",
                    oneStep());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the stored row carries the key, the number, the organization, the author and stripped texts.
            ArgumentCaptor<CompliancePlaybook> saved = ArgumentCaptor.forClass(CompliancePlaybook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            CompliancePlaybook playbook = saved.getValue();
            assertThat(playbook.getKey()).isEqualTo("KPBK-01");
            assertThat(playbook.getNumber()).isEqualTo(1);
            assertThat(playbook.getOrganizationId()).isEqualTo(organizationId);
            assertThat(playbook.getCreatedById()).isEqualTo(admin.getId());
            assertThat(playbook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(playbook.getTitle()).isEqualTo("Ransomware");
            assertThat(playbook.getDescription()).isNull();
            assertThat(playbook.getSteps()).containsExactly(
                    new CompliancePlaybookStep("Isolate", "Cut the host off", null, "Host offline"));
        }

        @Test
        @DisplayName("A number past 99 keeps all its digits in the key")
        void numberPastNinetyNine_keepsAllDigits() {
            // Arrange: the counter hands out 123.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn(123);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn("KPBK");
            theSaveAnswersTheSavedPlaybook();
            CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Phishing", null, oneStep());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the key is KPBK-123.
            ArgumentCaptor<CompliancePlaybook> saved = ArgumentCaptor.forClass(CompliancePlaybook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("KPBK-123");
        }

        @Test
        @DisplayName("A saved prefix is read after the PLAYBOOK number is claimed and keys the playbook")
        void savedPrefix_isReadAfterTheClaimAndKeysThePlaybook() {
            // Arrange: the organization saved RUN as its playbook prefix, and its sequence hands out 4.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn(4);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn("RUN");
            theSaveAnswersTheSavedPlaybook();
            CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Phishing", null, oneStep());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the number is claimed first, the prefix read after it, and the key is RUN-04.
            InOrder order = inOrder(keySequenceService, keySequenceQueryService, playbookRepository);
            order.verify(keySequenceService).nextNumber(organizationId, KeySequenceKind.PLAYBOOK);
            order.verify(keySequenceQueryService).getPrefix(organizationId, KeySequenceKind.PLAYBOOK);
            ArgumentCaptor<CompliancePlaybook> saved = ArgumentCaptor.forClass(CompliancePlaybook.class);
            order.verify(playbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("RUN-04");
            assertThat(saved.getValue().getNumber()).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("Updating a playbook")
    class UpdatePlaybook {

        @Test
        @DisplayName("An update based on the stored version replaces the texts and steps and records the editor")
        void storedVersion_replacesTheContentAndRecordsTheEditor() {
            // Arrange: the playbook is stored at version 2 and the client read version 2.
            aStoredPlaybookAtVersion(2);
            theSaveAnswersTheSavedPlaybook();
            List<CompliancePlaybookStep> newSteps = new ArrayList<>();
            newSteps.add(new CompliancePlaybookStep("Notify", "Tell the officer", "mail officer", "Officer told"));
            newSteps.add(new CompliancePlaybookStep("Restore", "Restore backups", null, "Service back"));
            CompliancePlaybookUpdateRequest request = new CompliancePlaybookUpdateRequest("New", "Why", newSteps, 2);

            // Act: an admin saves the edit.
            service.updatePlaybook(admin, organizationId, playbookId, request);

            // Assert: the saved playbook holds the new content and the editor, and keeps its key.
            ArgumentCaptor<CompliancePlaybook> saved = ArgumentCaptor.forClass(CompliancePlaybook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            CompliancePlaybook playbook = saved.getValue();
            assertThat(playbook.getTitle()).isEqualTo("New");
            assertThat(playbook.getDescription()).isEqualTo("Why");
            assertThat(playbook.getSteps()).containsExactlyElementsOf(newSteps);
            assertThat(playbook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(playbook.getKey()).isEqualTo("KPBK-01");
        }

        @Test
        @DisplayName("An update based on an older version is refused and nothing is saved")
        void olderVersion_isRefusedAndNothingIsSaved() {
            // Arrange: someone saved the playbook after the client read version 1.
            aStoredPlaybookAtVersion(2);
            CompliancePlaybookUpdateRequest request = new CompliancePlaybookUpdateRequest("New", null, oneStep(), 1);

            // Act and Assert: the edit is refused with the version conflict code.
            assertThatThrownBy(() -> service.updatePlaybook(admin, organizationId, playbookId, request))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_VERSION_OUTDATED.getCode()));
            verify(playbookRepository, never()).saveAndFlush(any(CompliancePlaybook.class));
        }
    }

    @Nested
    @DisplayName("Deleting a playbook")
    class DeletePlaybook {

        @Test
        @DisplayName("A playbook nothing uses is soft deleted")
        void unusedPlaybook_isSoftDeleted() {
            // Arrange: no vulnerability names the playbook.
            aStoredPlaybookAtVersion(0);
            when(vulnerabilityQueryService.getKeysByPlaybookId(organizationId, playbookId))
                    .thenReturn(new ArrayList<>());

            // Act: an admin deletes the playbook.
            service.deletePlaybook(admin, organizationId, playbookId);

            // Assert: the playbook is marked deleted.
            verify(playbookRepository).deleteByIdWithoutRelations(playbookId);
        }

        @Test
        @DisplayName("A playbook vulnerabilities name is refused with their keys and stays")
        void playbookNamedByVulnerabilities_isRefusedAndStays() {
            // Arrange: two vulnerabilities name the playbook.
            aStoredPlaybookAtVersion(0);
            List<String> vulnerabilityKeys = List.of("KVE-01", "KVE-04");
            when(vulnerabilityQueryService.getKeysByPlaybookId(organizationId, playbookId)).thenReturn(vulnerabilityKeys);

            // Act and Assert: the delete is refused with 409 naming the vulnerabilities, and nothing is deleted.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("vulnerabilityKeys", vulnerabilityKeys);
                    });
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A playbook drills exercise is refused with their keys and stays")
        void playbookExercisedByDrills_isRefusedAndStays() {
            // Arrange: two drills exercise the playbook and no vulnerability names it.
            aStoredPlaybookAtVersion(0);
            List<String> drillKeys = List.of("KDRL-02", "KDRL-05");
            when(drillQueryService.getKeysByPlaybookId(organizationId, playbookId)).thenReturn(drillKeys);
            when(vulnerabilityQueryService.getKeysByPlaybookId(organizationId, playbookId))
                    .thenReturn(new ArrayList<>());

            // Act and Assert: the delete is refused with 409 naming the drills, and nothing is deleted.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("drillKeys", drillKeys);
                    });
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A playbook the organization does not own reads as missing and asks no other domain")
        void playbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live playbook with the ID.
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the delete answers not found and never reaches the vulnerability domain.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(drillQueryService, vulnerabilityQueryService);
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }
    }
}
