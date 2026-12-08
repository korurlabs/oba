package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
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
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookStepRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookStep;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapper;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperHelper;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperImpl;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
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
 * with the counter's number, an update must be based on the stored version, and a playbook that an open drill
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
@DisplayName("Writing playbooks")
class PlaybookServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The playbook the update and delete act on.
    private final UUID playbookId = UUID.randomUUID();

    // Saves and deletes the playbooks.
    @Mock
    private PlaybookRepository playbookRepository;

    // Builds the answer of a write; its output is not what these tests check.
    @Mock
    private PlaybookQueryService playbookQueryService;

    // Hands out the playbook numbers of the key sequence.
    @Mock
    private KeySequenceService keySequenceService;

    // Answers the playbook key prefix in force.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Names the open drill tickets that still rehearse a playbook.
    @Mock
    private TicketQueryService ticketQueryService;

    // Names the vulnerabilities that still use a playbook.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // Raises the version of an updated playbook.
    @Mock
    private EntityManager entityManager;

    // The service under test.
    private PlaybookServiceImpl service;

    // The admin who writes.
    private User admin;

    @BeforeEach
    void setUp() {
        PlaybookValidator validator = new PlaybookValidator(playbookRepository, loggingService);
        PlaybookMapper mapper = new PlaybookMapperImpl();
        service = new PlaybookServiceImpl(playbookRepository, entityManager, mapper, new PlaybookMapperHelper(mapper), validator,
                playbookQueryService, keySequenceService, keySequenceQueryService, ticketQueryService,
                vulnerabilityQueryService, loggingService);
        admin = User.builder().id(UUID.randomUUID()).build();
    }

    private static List<PlaybookStepRequest> oneStep() {
        List<PlaybookStepRequest> steps = new ArrayList<>();
        steps.add(new PlaybookStepRequest(" Isolate ", " Cut the host off ", null, " Host offline "));
        return steps;
    }

    private void theSaveAnswersTheSavedPlaybook() {
        when(playbookRepository.saveAndFlush(any(Playbook.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Playbook aStoredPlaybookAtVersion(long version) {
        Playbook storedPlaybook = Playbook.builder().id(playbookId).organizationId(organizationId)
                .number(1).key("KPBK-01").title("Old").version(version).build();
        PlaybookStep storedStep = PlaybookStep.builder().id(UUID.randomUUID()).position(0).title("Old")
                .instructions("Old").expectedOutcome("Old").playbook(storedPlaybook).build();
        storedPlaybook.getSteps().add(storedStep);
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
            PlaybookCreateRequest request = new PlaybookCreateRequest(" Ransomware ", "  ",
                    oneStep());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the stored row carries the key, the number, the organization, the author and stripped texts.
            ArgumentCaptor<Playbook> saved = ArgumentCaptor.forClass(Playbook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            Playbook playbook = saved.getValue();
            assertThat(playbook.getKey()).isEqualTo("KPBK-01");
            assertThat(playbook.getNumber()).isEqualTo(1);
            assertThat(playbook.getOrganizationId()).isEqualTo(organizationId);
            assertThat(playbook.getCreatedById()).isEqualTo(admin.getId());
            assertThat(playbook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(playbook.getTitle()).isEqualTo("Ransomware");
            assertThat(playbook.getDescription()).isNull();
            assertThat(playbook.getSteps())
                    .extracting(PlaybookStep::getPosition, PlaybookStep::getTitle, PlaybookStep::getInstructions,
                            PlaybookStep::getCommand, PlaybookStep::getExpectedOutcome, PlaybookStep::getPlaybook)
                    .containsExactly(tuple(0, "Isolate", "Cut the host off", null, "Host offline", playbook));
        }

        @Test
        @DisplayName("A number past 99 keeps all its digits in the key")
        void numberPastNinetyNine_keepsAllDigits() {
            // Arrange: the counter hands out 123.
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn(123);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn("KPBK");
            theSaveAnswersTheSavedPlaybook();
            PlaybookCreateRequest request = new PlaybookCreateRequest("Phishing", null, oneStep());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the key is KPBK-123.
            ArgumentCaptor<Playbook> saved = ArgumentCaptor.forClass(Playbook.class);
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
            PlaybookCreateRequest request = new PlaybookCreateRequest("Phishing", null, oneStep());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the number is claimed first, the prefix read after it, and the key is RUN-04.
            InOrder order = inOrder(keySequenceService, keySequenceQueryService, playbookRepository);
            order.verify(keySequenceService).nextNumber(organizationId, KeySequenceKind.PLAYBOOK);
            order.verify(keySequenceQueryService).getPrefix(organizationId, KeySequenceKind.PLAYBOOK);
            ArgumentCaptor<Playbook> saved = ArgumentCaptor.forClass(Playbook.class);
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
            List<PlaybookStepRequest> newSteps = new ArrayList<>();
            newSteps.add(new PlaybookStepRequest("Notify", "Tell the officer", "mail officer", "Officer told"));
            newSteps.add(new PlaybookStepRequest("Restore", "Restore backups", null, "Service back"));
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("New", "Why", newSteps, 2);

            // Act: an admin saves the edit.
            service.updatePlaybook(admin, organizationId, playbookId, request);

            // Assert: the saved playbook holds the new content and the editor, and keeps its key.
            ArgumentCaptor<Playbook> saved = ArgumentCaptor.forClass(Playbook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            Playbook playbook = saved.getValue();
            assertThat(playbook.getTitle()).isEqualTo("New");
            assertThat(playbook.getDescription()).isEqualTo("Why");
            assertThat(playbook.getSteps())
                    .extracting(PlaybookStep::getId, PlaybookStep::getPosition, PlaybookStep::getTitle,
                            PlaybookStep::getCommand, PlaybookStep::getPlaybook)
                    .containsExactly(tuple(null, 0, "Notify", "mail officer", playbook),
                            tuple(null, 1, "Restore", null, playbook));
            assertThat(playbook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(playbook.getKey()).isEqualTo("KPBK-01");
            // Assert: the version is raised before the save, so a step-only edit also hands out a new version.
            InOrder order = inOrder(entityManager, playbookRepository);
            order.verify(entityManager).lock(playbook, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
            order.verify(playbookRepository).saveAndFlush(playbook);
        }

        @Test
        @DisplayName("An update based on an older version is refused and nothing is saved")
        void olderVersion_isRefusedAndNothingIsSaved() {
            // Arrange: someone saved the playbook after the client read version 1.
            aStoredPlaybookAtVersion(2);
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("New", null, oneStep(), 1);

            // Act and Assert: the edit is refused with the version conflict code.
            assertThatThrownBy(() -> service.updatePlaybook(admin, organizationId, playbookId, request))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_VERSION_OUTDATED.getCode()));
            verify(playbookRepository, never()).saveAndFlush(any(Playbook.class));
            verifyNoInteractions(entityManager);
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
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("vulnerabilityKeys", vulnerabilityKeys);
                    });
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A playbook open drill tickets use is refused with their keys and stays")
        void playbookUsedByOpenDrillTickets_isRefusedAndStays() {
            // Arrange: two open drill tickets use the playbook and no vulnerability names it.
            aStoredPlaybookAtVersion(0);
            List<String> ticketKeys = List.of("KZN-302", "OPS-15");
            when(ticketQueryService.getOpenDrillKeysByPlaybookId(organizationId, playbookId)).thenReturn(ticketKeys);
            when(vulnerabilityQueryService.getKeysByPlaybookId(organizationId, playbookId))
                    .thenReturn(new ArrayList<>());

            // Act and Assert: the delete is refused with 409 naming the drill tickets, and nothing is deleted.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("ticketKeys", ticketKeys);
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
            verifyNoInteractions(ticketQueryService, vulnerabilityQueryService);
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }
    }
}
