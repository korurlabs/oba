package com.korur.oba.apps.kazan.runbook.service.impl;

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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookStepRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.entity.RunbookStep;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapper;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapperHelper;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapperImpl;
import com.korur.oba.apps.kazan.runbook.repository.RunbookRepository;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.runbook.validator.RunbookLinkValidator;
import com.korur.oba.apps.kazan.runbook.validator.RunbookValidator;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the write rules of the runbook service over a real mapper and validator: the key joins the prefix in force
 * with the counter's number, an update must be based on the stored version, and a runbook that an open drill
 * ticket or a vulnerability names is never deleted.
 *
 * Bigger picture:
 * The key is what admins cite in drill tickets and vulnerabilities, so it must be unique and stable; a delete that
 * left an open drill ticket or a vulnerability pointing at nothing would break its steps or its answer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing runbooks")
class RunbookServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The runbook the update and delete act on.
    private final UUID runbookId = UUID.randomUUID();

    // Saves and deletes the runbooks.
    @Mock
    private RunbookRepository runbookRepository;

    // Builds the answer of a write; its output is not what these tests check.
    @Mock
    private RunbookQueryService runbookQueryService;

    // Hands out the runbook numbers of the key sequence.
    @Mock
    private KeySequenceService keySequenceService;

    // Answers the runbook key prefix in force.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Names the open drill tickets that still rehearse a runbook.
    @Mock
    private TicketQueryService ticketQueryService;

    // Names the vulnerabilities that still use a runbook.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Names the playbooks that still list a runbook.
    @Mock
    private PlaybookQueryService playbookQueryService;

    // Answers which controls are controls of the organization, and their summaries.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Answers which assets may be linked, and their summaries.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The moment every write of these tests happens at.
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

    // The service under test.
    private RunbookServiceImpl service;

    // The admin who writes.
    private User admin;

    @BeforeEach
    void setUp() {
        RunbookValidator validator = new RunbookValidator(runbookRepository, loggingService);
        RunbookMapper mapper = new RunbookMapperImpl();
        RunbookLinkValidator linkValidator = new RunbookLinkValidator(controlQueryService, assetQueryService,
                loggingService);
        service = new RunbookServiceImpl(runbookRepository, mapper, new RunbookMapperHelper(mapper), validator,
                linkValidator, runbookQueryService, keySequenceService, keySequenceQueryService, ticketQueryService,
                vulnerabilityQueryService, playbookQueryService, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
        admin = User.builder().id(UUID.randomUUID()).build();
    }

    private static List<RunbookStepRequest> oneStep() {
        List<RunbookStepRequest> steps = new ArrayList<>();
        steps.add(new RunbookStepRequest(" Isolate ", " Cut the host off ", null, " Host offline "));
        return steps;
    }

    private void theSaveAnswersTheSavedRunbook() {
        when(runbookRepository.saveAndFlush(any(Runbook.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Runbook buildStoredRunbook(long version) {
        Runbook storedRunbook = Runbook.builder().id(runbookId).organizationId(organizationId)
                .number(1).key("KRBK-01").title("Old").version(version).build();
        RunbookStep storedStep = RunbookStep.builder().id(UUID.randomUUID()).position(0).title("Old")
                .instructions("Old").expectedOutcome("Old").runbook(storedRunbook).build();
        storedRunbook.getSteps().add(storedStep);
        return storedRunbook;
    }

    private Runbook aStoredRunbookAtVersion(long version) {
        Runbook storedRunbook = buildStoredRunbook(version);
        when(runbookRepository.findByIdAndOrganizationId(runbookId, organizationId))
                .thenReturn(Optional.of(storedRunbook));
        return storedRunbook;
    }

    private Runbook aLockedRunbookAtVersion(long version) {
        Runbook storedRunbook = buildStoredRunbook(version);
        when(runbookRepository.findByIdAndOrganizationIdForUpdate(runbookId, organizationId))
                .thenReturn(Optional.of(storedRunbook));
        return storedRunbook;
    }

    private static String codeOf(Throwable exception) {
        return ((ApplicationException) exception).getErrorCode();
    }

    @Nested
    @DisplayName("Creating a runbook")
    class CreateRunbook {

        @Test
        @DisplayName("The first runbook is keyed KRBK-01 and stored with stripped texts for the organization")
        void firstRunbook_isKeyedWithThePrefixAndTwoDigits() {
            // Arrange: the counter hands out 1 and the prefix in force is KRBK.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.RUNBOOK)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RUNBOOK)).thenReturn("KRBK");
            theSaveAnswersTheSavedRunbook();
            RunbookCreateRequest request = new RunbookCreateRequest(" Ransomware ", "  ",
                    oneStep(), new ArrayList<>(), new ArrayList<>());

            // Act: an admin creates the runbook.
            service.createRunbook(admin, organizationId, request);

            // Assert: the stored row carries the key, the number, the organization, the author and stripped texts.
            ArgumentCaptor<Runbook> saved = ArgumentCaptor.forClass(Runbook.class);
            verify(runbookRepository).saveAndFlush(saved.capture());
            Runbook runbook = saved.getValue();
            assertThat(runbook.getKey()).isEqualTo("KRBK-01");
            assertThat(runbook.getNumber()).isEqualTo(1);
            assertThat(runbook.getOrganizationId()).isEqualTo(organizationId);
            assertThat(runbook.getCreatedById()).isEqualTo(admin.getId());
            assertThat(runbook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(runbook.getTitle()).isEqualTo("Ransomware");
            assertThat(runbook.getDescription()).isNull();
            assertThat(runbook.getSteps())
                    .extracting(RunbookStep::getPosition, RunbookStep::getTitle, RunbookStep::getInstructions,
                            RunbookStep::getCommand, RunbookStep::getExpectedOutcome, RunbookStep::getRunbook)
                    .containsExactly(tuple(0, "Isolate", "Cut the host off", null, "Host offline", runbook));
        }

        @Test
        @DisplayName("A number past 99 keeps all its digits in the key")
        void numberPastNinetyNine_keepsAllDigits() {
            // Arrange: the counter hands out 123.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.RUNBOOK)).thenReturn(123);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RUNBOOK)).thenReturn("KRBK");
            theSaveAnswersTheSavedRunbook();
            RunbookCreateRequest request = new RunbookCreateRequest("Phishing", null, oneStep(),
                    new ArrayList<>(), new ArrayList<>());

            // Act: an admin creates the runbook.
            service.createRunbook(admin, organizationId, request);

            // Assert: the key is KRBK-123.
            ArgumentCaptor<Runbook> saved = ArgumentCaptor.forClass(Runbook.class);
            verify(runbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("KRBK-123");
        }

        @Test
        @DisplayName("A saved prefix is read after the RUNBOOK number is claimed and keys the runbook")
        void savedPrefix_isReadAfterTheClaimAndKeysTheRunbook() {
            // Arrange: the organization saved RUN as its runbook prefix, and its sequence hands out 4.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.RUNBOOK)).thenReturn(4);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RUNBOOK)).thenReturn("RUN");
            theSaveAnswersTheSavedRunbook();
            RunbookCreateRequest request = new RunbookCreateRequest("Phishing", null, oneStep(),
                    new ArrayList<>(), new ArrayList<>());

            // Act: an admin creates the runbook.
            service.createRunbook(admin, organizationId, request);

            // Assert: the number is claimed first, the prefix read after it, and the key is RUN-04.
            InOrder order = inOrder(keySequenceService, keySequenceQueryService, runbookRepository);
            order.verify(keySequenceService).nextNumber(organizationId, KeySequenceKind.RUNBOOK);
            order.verify(keySequenceQueryService).getPrefix(organizationId, KeySequenceKind.RUNBOOK);
            ArgumentCaptor<Runbook> saved = ArgumentCaptor.forClass(Runbook.class);
            order.verify(runbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("RUN-04");
            assertThat(saved.getValue().getNumber()).isEqualTo(4);
        }

        /**
         * A create links the checked controls and assets of the organization to the new runbook.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A new runbook is stored with the controls it implements and the assets it acts on")
        void controlsAndAssets_areLinkedToTheNewRunbook() {
            // Arrange: the organization has the named control and the named active inventory asset.
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).build();
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            when(controlQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(control));
            when(assetQueryService.getLinkableEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(asset));
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.RUNBOOK)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RUNBOOK)).thenReturn("KRBK");
            theSaveAnswersTheSavedRunbook();
            RunbookCreateRequest request = new RunbookCreateRequest("Restore Postgres", null, oneStep(),
                    List.of(control.getId()), List.of(asset.getId()));

            // Act: an admin creates the runbook.
            service.createRunbook(admin, organizationId, request);

            // Assert: the stored runbook links exactly the control and the asset.
            ArgumentCaptor<Runbook> saved = ArgumentCaptor.forClass(Runbook.class);
            verify(runbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getControls()).containsExactly(control);
            assertThat(saved.getValue().getAssets()).containsExactly(asset);
        }

        /**
         * A control of another organization refuses the create before a number is claimed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A control of another organization refuses the create and nothing is saved")
        void foreignControl_refusesTheCreate() {
            // Arrange: the named control is no control of the organization.
            RunbookCreateRequest request = new RunbookCreateRequest("Restore Postgres", null, oneStep(),
                    List.of(UUID.randomUUID()), new ArrayList<>());

            // Act and Assert: the create is refused with the control code, and no number is claimed.
            assertThatThrownBy(() -> service.createRunbook(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.VAL_RUNBOOK_CONTROL_NOT_FOUND.getCode()));
            verify(runbookRepository, never()).saveAndFlush(any(Runbook.class));
            verify(keySequenceService, never()).nextNumber(organizationId, KeySequenceKind.RUNBOOK);
        }
    }

    @Nested
    @DisplayName("Updating a runbook")
    class UpdateRunbook {

        @Test
        @DisplayName("An update based on the stored version replaces the texts and steps and records the editor")
        void storedVersion_replacesTheContentAndRecordsTheEditor() {
            // Arrange: the runbook is stored at version 2 and the client read version 2.
            aLockedRunbookAtVersion(2);
            theSaveAnswersTheSavedRunbook();
            List<RunbookStepRequest> newSteps = new ArrayList<>();
            newSteps.add(new RunbookStepRequest("Notify", "Tell the officer", "mail officer", "Officer told"));
            newSteps.add(new RunbookStepRequest("Restore", "Restore backups", null, "Service back"));
            RunbookUpdateRequest request = new RunbookUpdateRequest("New", "Why", newSteps,
                    new ArrayList<>(), new ArrayList<>(), 2);

            // Act: an admin saves the edit.
            service.updateRunbook(admin, organizationId, runbookId, request);

            // Assert: the saved runbook holds the new content and the editor, and keeps its key.
            ArgumentCaptor<Runbook> saved = ArgumentCaptor.forClass(Runbook.class);
            verify(runbookRepository).saveAndFlush(saved.capture());
            Runbook runbook = saved.getValue();
            assertThat(runbook.getTitle()).isEqualTo("New");
            assertThat(runbook.getDescription()).isEqualTo("Why");
            assertThat(runbook.getSteps())
                    .extracting(RunbookStep::getId, RunbookStep::getPosition, RunbookStep::getTitle,
                            RunbookStep::getCommand, RunbookStep::getRunbook)
                    .containsExactly(tuple(null, 0, "Notify", "mail officer", runbook),
                            tuple(null, 1, "Restore", null, runbook));
            assertThat(runbook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(runbook.getKey()).isEqualTo("KRBK-01");
            // Assert: the runbook was read under the row lock, and the save stamps the time of the edit, which always
            // writes the row, so a step-only edit also hands out a new version.
            verify(runbookRepository).findByIdAndOrganizationIdForUpdate(runbookId, organizationId);
            assertThat(runbook.getUpdatedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("An update that changes only the steps still stamps the runbook row, so its version is raised")
        void stepsOnly_stampsTheRunbookRow() {
            // Arrange: the runbook is stored at version 2 with title "Old"; the edit keeps the texts and changes
            // a step.
            aLockedRunbookAtVersion(2);
            theSaveAnswersTheSavedRunbook();
            RunbookUpdateRequest request = new RunbookUpdateRequest("Old", null, oneStep(),
                    new ArrayList<>(), new ArrayList<>(), 2);

            // Act: an admin saves the edit.
            service.updateRunbook(admin, organizationId, runbookId, request);

            // Assert: the saved runbook carries the time of the edit and its editor.
            ArgumentCaptor<Runbook> saved = ArgumentCaptor.forClass(Runbook.class);
            verify(runbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getUpdatedAt()).isEqualTo(NOW);
            assertThat(saved.getValue().getUpdatedById()).isEqualTo(admin.getId());
        }

        /**
         * An update makes the links exactly the request's controls and assets.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An update replaces the linked controls and assets as a whole")
        void update_replacesTheLinks() {
            // Arrange: the runbook links an old control and an old asset; the edit names a new control and no asset.
            Runbook storedRunbook = aLockedRunbookAtVersion(2);
            storedRunbook.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            storedRunbook.getAssets().add(ComplianceAsset.builder().id(UUID.randomUUID()).build());
            ComplianceControl newControl = ComplianceControl.builder().id(UUID.randomUUID()).build();
            when(controlQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(newControl));
            theSaveAnswersTheSavedRunbook();
            RunbookUpdateRequest request = new RunbookUpdateRequest("Old", null, oneStep(),
                    List.of(newControl.getId()), new ArrayList<>(), 2);

            // Act: an admin saves the edit.
            service.updateRunbook(admin, organizationId, runbookId, request);

            // Assert: the runbook links only the new control and no asset.
            assertThat(storedRunbook.getControls()).containsExactly(newControl);
            assertThat(storedRunbook.getAssets()).isEmpty();
        }

        @Test
        @DisplayName("An update based on an older version is refused and nothing is saved")
        void olderVersion_isRefusedAndNothingIsSaved() {
            // Arrange: someone saved the runbook after the client read version 1.
            Runbook storedRunbook = aLockedRunbookAtVersion(2);
            RunbookUpdateRequest request = new RunbookUpdateRequest("New", null, oneStep(),
                    new ArrayList<>(), new ArrayList<>(), 1);

            // Act and Assert: the edit is refused with the version conflict code.
            assertThatThrownBy(() -> service.updateRunbook(admin, organizationId, runbookId, request))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_VERSION_OUTDATED.getCode()));
            verify(runbookRepository, never()).saveAndFlush(any(Runbook.class));
            assertThat(storedRunbook.getTitle()).isEqualTo("Old");
        }
    }

    @Nested
    @DisplayName("Deleting a runbook")
    class DeleteRunbook {

        @Test
        @DisplayName("A runbook nothing uses is soft deleted")
        void unusedRunbook_isSoftDeleted() {
            // Arrange: no vulnerability names the runbook.
            aStoredRunbookAtVersion(0);
            when(vulnerabilityQueryService.getKeysByRunbookId(organizationId, runbookId))
                    .thenReturn(new ArrayList<>());

            // Act: an admin deletes the runbook.
            service.deleteRunbook(admin, organizationId, runbookId);

            // Assert: the runbook is marked deleted.
            verify(runbookRepository).deleteByIdWithoutRelations(runbookId);
        }

        @Test
        @DisplayName("A runbook vulnerabilities name is refused with their keys and stays")
        void runbookNamedByVulnerabilities_isRefusedAndStays() {
            // Arrange: two vulnerabilities name the runbook.
            aStoredRunbookAtVersion(0);
            List<String> vulnerabilityKeys = List.of("KVE-01", "KVE-04");
            when(vulnerabilityQueryService.getKeysByRunbookId(organizationId, runbookId)).thenReturn(vulnerabilityKeys);

            // Act and Assert: the delete is refused with 409 naming the vulnerabilities, and nothing is deleted.
            assertThatThrownBy(() -> service.deleteRunbook(admin, organizationId, runbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("vulnerabilityKeys", vulnerabilityKeys);
                    });
            verify(runbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A runbook open drill tickets use is refused with their keys and stays")
        void runbookUsedByOpenDrillTickets_isRefusedAndStays() {
            // Arrange: two open drill tickets use the runbook and no vulnerability names it.
            aStoredRunbookAtVersion(0);
            List<String> ticketKeys = List.of("KZN-302", "OPS-15");
            when(ticketQueryService.getOpenDrillKeysByRunbookId(organizationId, runbookId)).thenReturn(ticketKeys);
            when(vulnerabilityQueryService.getKeysByRunbookId(organizationId, runbookId))
                    .thenReturn(new ArrayList<>());

            // Act and Assert: the delete is refused with 409 naming the drill tickets, and nothing is deleted.
            assertThatThrownBy(() -> service.deleteRunbook(admin, organizationId, runbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("ticketKeys", ticketKeys);
                    });
            verify(runbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A runbook playbooks list is refused with their keys and stays")
        void runbookListedByPlaybooks_isRefusedAndStays() {
            // Arrange: a playbook lists the runbook, and no drill ticket or vulnerability names it.
            aStoredRunbookAtVersion(0);
            List<String> playbookKeys = List.of("KPBK-02");
            when(playbookQueryService.listKeysByRunbookId(organizationId, runbookId)).thenReturn(playbookKeys);

            // Act and Assert: the delete is refused with 409 naming the playbook, and nothing is deleted.
            assertThatThrownBy(() -> service.deleteRunbook(admin, organizationId, runbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("playbookKeys", playbookKeys);
                    });
            verify(runbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A runbook the organization does not own reads as missing and asks no other domain")
        void runbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live runbook with the ID.
            when(runbookRepository.findByIdAndOrganizationId(runbookId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the delete answers not found and never reaches the vulnerability domain.
            assertThatThrownBy(() -> service.deleteRunbook(admin, organizationId, runbookId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(ticketQueryService, vulnerabilityQueryService, playbookQueryService);
            verify(runbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }
    }
}
