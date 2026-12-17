package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.service.AlertRouteQueryService;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapper;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperHelper;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperImpl;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the write rules of the playbook service over a real mapper, mapper helper and validator: the key joins the
 * prefix in force with the counter's number, the entries must name live runbooks once, an update must be based on
 * the stored version and raises it, and a delete is soft.
 *
 * Bigger picture:
 * The key is what an alert route and a ticket cite, so it must be unique and stable; a playbook naming a runbook the
 * organization does not have would leave the agent without its guide.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing playbooks")
class PlaybookServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The playbook the update and delete act on.
    private final UUID playbookId = UUID.randomUUID();

    // A live runbook of the organization the entries name.
    private final UUID runbookId = UUID.randomUUID();

    // Saves and deletes the playbooks.
    @Mock
    private PlaybookRepository playbookRepository;

    // Builds the answer of a write; its output is not what these tests check.
    @Mock
    private PlaybookQueryService playbookQueryService;

    // Answers which runbooks are live runbooks of the organization.
    @Mock
    private RunbookQueryService runbookQueryService;

    // Hands out the playbook numbers of the key sequence.
    @Mock
    private KeySequenceService keySequenceService;

    // Answers the playbook key prefix in force.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Names the open tickets worked by a playbook about to be deleted; none unless a test says so.
    @Mock
    private TicketQueryService ticketQueryService;

    // Names the alert routes that use a playbook about to be deleted; none unless a test says so.
    @Mock
    private AlertRouteQueryService alertRouteQueryService;

    // Answers which controls are controls of the organization, and their summaries.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The moment every write of these tests happens at.
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

    // The service under test.
    private PlaybookServiceImpl service;

    // The admin who writes.
    private User admin;

    @BeforeEach
    void setUp() {
        PlaybookValidator validator = new PlaybookValidator(playbookRepository, runbookQueryService,
                controlQueryService, loggingService);
        PlaybookMapper mapper = new PlaybookMapperImpl();
        service = new PlaybookServiceImpl(playbookRepository, mapper, new PlaybookMapperHelper(),
                validator, playbookQueryService, keySequenceService, keySequenceQueryService, ticketQueryService,
                alertRouteQueryService, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
        admin = User.builder().id(UUID.randomUUID()).build();
    }

    private List<UUID> oneEntry() {
        return List.of(runbookId);
    }

    private Runbook theRunbookIsLive() {
        Runbook runbook = Runbook.builder().id(runbookId).number(1).key("KRBK-01").build();
        when(runbookQueryService.getEntitiesByIds(organizationId, oneEntry())).thenReturn(Map.of(runbookId, runbook));
        return runbook;
    }

    private void theSaveAnswersTheSavedPlaybook() {
        when(playbookRepository.saveAndFlush(any(Playbook.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Playbook buildStoredPlaybook(long version) {
        Playbook storedPlaybook = Playbook.builder().id(playbookId).organizationId(organizationId)
                .number(1).key("KPBK-01").title("Old").version(version).build();
        storedPlaybook.getRunbooks().add(Runbook.builder().id(UUID.randomUUID()).number(9).key("KRBK-09").build());
        return storedPlaybook;
    }

    private Playbook aStoredPlaybookAtVersion(long version) {
        Playbook storedPlaybook = buildStoredPlaybook(version);
        when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                .thenReturn(Optional.of(storedPlaybook));
        return storedPlaybook;
    }

    private Playbook aLockedPlaybookAtVersion(long version) {
        Playbook storedPlaybook = buildStoredPlaybook(version);
        when(playbookRepository.findByIdAndOrganizationIdForUpdate(playbookId, organizationId))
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
        @DisplayName("The first playbook is keyed KPBK-01 and stored with stripped texts and its entries")
        void firstPlaybook_isKeyedWithThePrefixInForce() {
            // Arrange: the runbook is live, the counter hands out 1 and the prefix in force is KPBK.
            theRunbookIsLive();
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn("KPBK");
            theSaveAnswersTheSavedPlaybook();
            PlaybookCreateRequest request = new PlaybookCreateRequest(" Outage ", "  ", oneEntry(), new ArrayList<>());

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the stored playbook carries the key, the organization, the editor and the entry.
            ArgumentCaptor<Playbook> saved = ArgumentCaptor.forClass(Playbook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("KPBK-01");
            assertThat(saved.getValue().getNumber()).isEqualTo(1);
            assertThat(saved.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getValue().getTitle()).isEqualTo("Outage");
            assertThat(saved.getValue().getDescription()).isNull();
            assertThat(saved.getValue().getCreatedById()).isEqualTo(admin.getId());
            assertThat(saved.getValue().getRunbooks()).extracting(Runbook::getId).containsExactly(runbookId);
        }

        @Test
        @DisplayName("Entries naming a runbook the organization does not have are refused before a number is taken")
        void unknownRunbook_isRefusedBeforeANumberIsTaken() {
            // Arrange: the runbook is no live runbook of the organization.
            when(runbookQueryService.getEntitiesByIds(organizationId, oneEntry())).thenReturn(Map.of());
            PlaybookCreateRequest request = new PlaybookCreateRequest("Outage", null, oneEntry(), new ArrayList<>());

            // Act and Assert: the create is refused with KAZ_VAL_095, no number is used and nothing is saved.
            assertThatThrownBy(() -> service.createPlaybook(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode()));
            verifyNoInteractions(keySequenceService);
            verify(playbookRepository, never()).saveAndFlush(any(Playbook.class));
        }

        /**
         * A create links the checked controls of the organization to the new playbook.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A new playbook is stored with the controls it implements")
        void controls_areLinkedToTheNewPlaybook() {
            // Arrange: the runbook is live and the organization has the named control.
            theRunbookIsLive();
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).build();
            when(controlQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(control));
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK)).thenReturn("KPBK");
            theSaveAnswersTheSavedPlaybook();
            PlaybookCreateRequest request = new PlaybookCreateRequest("Outage", null, oneEntry(),
                    List.of(control.getId()));

            // Act: an admin creates the playbook.
            service.createPlaybook(admin, organizationId, request);

            // Assert: the stored playbook links exactly the control.
            ArgumentCaptor<Playbook> saved = ArgumentCaptor.forClass(Playbook.class);
            verify(playbookRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getControls()).containsExactly(control);
        }

        /**
         * A control of another organization refuses the create before a number is taken.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A control of another organization refuses the create and nothing is saved")
        void foreignControl_refusesTheCreate() {
            // Arrange: the runbook is live but the named control is no control of the organization.
            theRunbookIsLive();
            PlaybookCreateRequest request = new PlaybookCreateRequest("Outage", null, oneEntry(),
                    List.of(UUID.randomUUID()));

            // Act and Assert: the create is refused with KAZ_VAL_108, no number is used and nothing is saved.
            assertThatThrownBy(() -> service.createPlaybook(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_CONTROL_NOT_FOUND.getCode()));
            verifyNoInteractions(keySequenceService);
            verify(playbookRepository, never()).saveAndFlush(any(Playbook.class));
        }
    }

    @Nested
    @DisplayName("Updating a playbook")
    class UpdatePlaybook {

        @Test
        @DisplayName("An update based on the stored version stamps the row and replaces the fields and entries")
        void currentVersion_isSavedWithARaisedVersion() {
            // Arrange: the playbook is stored at version 3 and the runbook is live.
            Playbook storedPlaybook = aLockedPlaybookAtVersion(3);
            theRunbookIsLive();
            theSaveAnswersTheSavedPlaybook();
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("New", "Scenario", oneEntry(),
                    new ArrayList<>(), 3);

            // Act: an admin updates the playbook.
            service.updatePlaybook(admin, organizationId, playbookId, request);

            // Assert: the row is stamped with the time of the edit, which always writes it and so raises the version,
            // the fields are copied and the set is exactly the request's runbook.
            assertThat(storedPlaybook.getUpdatedAt()).isEqualTo(NOW);
            assertThat(storedPlaybook.getTitle()).isEqualTo("New");
            assertThat(storedPlaybook.getDescription()).isEqualTo("Scenario");
            assertThat(storedPlaybook.getUpdatedById()).isEqualTo(admin.getId());
            assertThat(storedPlaybook.getRunbooks()).extracting(Runbook::getId).containsExactly(runbookId);
        }

        /**
         * An update makes the linked controls exactly the request's controls.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An update replaces the linked controls as a whole")
        void update_replacesTheControls() {
            // Arrange: the playbook links an old control, and the edit names none.
            Playbook storedPlaybook = aLockedPlaybookAtVersion(3);
            storedPlaybook.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            theRunbookIsLive();
            theSaveAnswersTheSavedPlaybook();
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("New", null, oneEntry(), new ArrayList<>(), 3);

            // Act: an admin updates the playbook.
            service.updatePlaybook(admin, organizationId, playbookId, request);

            // Assert: the playbook links no control any more.
            assertThat(storedPlaybook.getControls()).isEmpty();
        }

        @Test
        @DisplayName("An update based on an older version is refused with 409 and changes nothing")
        void olderVersion_isRefused() {
            // Arrange: the playbook is stored at version 3, the client read version 2.
            Playbook storedPlaybook = aLockedPlaybookAtVersion(3);
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("New", null, oneEntry(), new ArrayList<>(), 2);

            // Act and Assert: the update is refused with KAZ_STA_041 and the playbook keeps its title.
            assertThatThrownBy(() -> service.updatePlaybook(admin, organizationId, playbookId, request))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_VERSION_OUTDATED.getCode()));
            assertThat(storedPlaybook.getTitle()).isEqualTo("Old");
            verify(playbookRepository, never()).saveAndFlush(any(Playbook.class));
        }
    }

    @Nested
    @DisplayName("Deleting a playbook")
    class DeletePlaybook {

        @Test
        @DisplayName("A playbook of the organization is soft deleted")
        void playbookOfTheOrganization_isSoftDeleted() {
            // Arrange: the organization has the playbook.
            aStoredPlaybookAtVersion(0);

            // Act: an admin deletes the playbook.
            service.deletePlaybook(admin, organizationId, playbookId);

            // Assert: the playbook is marked deleted.
            verify(playbookRepository).deleteByIdWithoutRelations(playbookId);
        }

        @Test
        @DisplayName("A playbook an open ticket is worked by is refused with the ticket keys and stays")
        void playbookUsedByOpenTicket_isRefusedNamingTheTickets() {
            // Arrange: an open incident and an open drill are worked by the playbook.
            aStoredPlaybookAtVersion(0);
            when(ticketQueryService.getOpenKeysByPlaybookId(organizationId, playbookId))
                    .thenReturn(List.of("OPS-4", "OPS-9"));

            // Act and Assert: the delete answers 409 naming both tickets and deletes nothing.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies((Throwable thrown) -> {
                        ApplicationException refusal = (ApplicationException) thrown;
                        assertThat(refusal.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE.getCode());
                        assertThat(refusal.getErrorValues()).containsEntry("ticketKeys", List.of("OPS-4", "OPS-9"));
                    });
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A playbook an alert route uses is refused with the routes' system keys and stays")
        void playbookUsedByAlertRoute_isRefusedNamingTheRoutes() {
            // Arrange: no open ticket, but two alert routes name the playbook.
            aStoredPlaybookAtVersion(0);
            when(alertRouteQueryService.listSystemKeysByPlaybookId(organizationId, playbookId))
                    .thenReturn(List.of("fabrikam", "kagi"));

            // Act and Assert: the delete answers 409 naming both routes and deletes nothing.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies((Throwable thrown) -> {
                        ApplicationException refusal = (ApplicationException) thrown;
                        assertThat(refusal.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE.getCode());
                        assertThat(refusal.getErrorValues())
                                .containsEntry("alertRouteSystemKeys", List.of("fabrikam", "kagi"));
                    });
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }

        @Test
        @DisplayName("A playbook the organization does not have reads as missing and stays")
        void playbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live playbook with the ID.
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the delete answers not found and deletes nothing.
            assertThatThrownBy(() -> service.deletePlaybook(admin, organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class);
            verify(playbookRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }
    }
}
