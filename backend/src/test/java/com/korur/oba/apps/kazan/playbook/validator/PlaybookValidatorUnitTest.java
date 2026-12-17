package com.korur.oba.apps.kazan.playbook.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the playbook rules: a lookup never leaks another organization's playbook, an update must be based on the
 * stored version, and the runbook IDs name each live runbook of the organization once.
 *
 * Bigger picture:
 * The agent that works an incident picks from the runbooks of a playbook; a runbook named twice or one the
 * organization does not have would be merged silently or hand it a missing guide.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Playbook rules")
class PlaybookValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The playbook every lookup asks for.
    private final UUID playbookId = UUID.randomUUID();

    // Answers the playbook lookups, scoped to the organization.
    @Mock
    private PlaybookRepository playbookRepository;

    // Answers which runbooks are live runbooks of the organization.
    @Mock
    private RunbookQueryService runbookQueryService;

    // Answers which controls are controls of the organization, and their summaries.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private PlaybookValidator validator;

    @BeforeEach
    void setUp() {
        validator = new PlaybookValidator(playbookRepository, runbookQueryService,
                controlQueryService, loggingService);
    }

    private Playbook storedPlaybookAtVersion(long version) {
        return Playbook.builder().id(playbookId).organizationId(organizationId).version(version).build();
    }

    private static Runbook runbook(UUID runbookId) {
        return Runbook.builder().id(runbookId).build();
    }

    private static ApplicationException asApplicationException(Throwable exception) {
        return (ApplicationException) exception;
    }

    @Nested
    @DisplayName("Finding a playbook of the organization")
    class EnsurePlaybookExists {

        @Test
        @DisplayName("A live playbook of the organization is returned")
        void livePlaybook_isReturned() {
            // Arrange: the organization has the playbook.
            Playbook storedPlaybook = storedPlaybookAtVersion(0);
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.of(storedPlaybook));

            // Act: the playbook is looked up.
            Playbook found = validator.ensurePlaybookExists(organizationId, playbookId);

            // Assert: the stored playbook comes back.
            assertThat(found).isSameAs(storedPlaybook);
        }

        @Test
        @DisplayName("A playbook the organization does not have is answered with 404 naming its ID")
        void missingPlaybook_isNotFound() {
            // Arrange: the organization has no live playbook with the ID.
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup is refused with KAZ_NOT_033.
            assertThatThrownBy(() -> validator.ensurePlaybookExists(organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.NOT_PLAYBOOK_FOUND.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("playbookId", playbookId);
                    });
        }
    }

    @Nested
    @DisplayName("Locking a playbook of the organization for an edit")
    class EnsurePlaybookExistsForUpdate {

        @Test
        @DisplayName("A live playbook of the organization is returned from the locked lookup")
        void livePlaybook_isReturnedLocked() {
            // Arrange: the organization has the playbook, answered by the locked lookup.
            Playbook storedPlaybook = storedPlaybookAtVersion(0);
            when(playbookRepository.findByIdAndOrganizationIdForUpdate(playbookId, organizationId))
                    .thenReturn(Optional.of(storedPlaybook));

            // Act: an edit locks the playbook.
            Playbook found = validator.ensurePlaybookExistsForUpdate(organizationId, playbookId);

            // Assert: the stored playbook comes back.
            assertThat(found).isSameAs(storedPlaybook);
        }

        @Test
        @DisplayName("A playbook the organization does not have is answered with 404 under the lock too")
        void missingPlaybook_isNotFound() {
            // Arrange: the organization has no live playbook with the ID.
            when(playbookRepository.findByIdAndOrganizationIdForUpdate(playbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup is refused with KAZ_NOT_033 naming the playbook.
            assertThatThrownBy(() -> validator.ensurePlaybookExistsForUpdate(organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.NOT_PLAYBOOK_FOUND.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("playbookId", playbookId);
                    });
        }
    }

    @Nested
    @DisplayName("Checking the version an update is based on")
    class EnsureVersion {

        @Test
        @DisplayName("An update based on the stored version goes through")
        void storedVersion_isAccepted() {
            // Arrange: the playbook is stored at version 2.
            Playbook storedPlaybook = storedPlaybookAtVersion(2);

            // Act and Assert: an update based on version 2 is not refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedPlaybook, 2))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update based on an older version is refused with 409 and the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: someone saved the playbook after the client read version 1.
            Playbook storedPlaybook = storedPlaybookAtVersion(2);

            // Act and Assert: the update is refused with KAZ_STA_041 naming the stored version.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedPlaybook, 1))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_VERSION_OUTDATED.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("version", 2L);
                    });
        }
    }

    @Nested
    @DisplayName("Checking the runbook IDs")
    class EnsureRunbooksUsable {

        @Test
        @DisplayName("Live runbooks of the organization named once each are returned in request order")
        void liveRunbooksOnce_areReturnedInRequestOrder() {
            // Arrange: both runbooks are live runbooks of the organization.
            UUID firstRunbookId = UUID.randomUUID();
            UUID secondRunbookId = UUID.randomUUID();
            Runbook first = runbook(firstRunbookId);
            Runbook second = runbook(secondRunbookId);
            List<UUID> runbookIds = List.of(secondRunbookId, firstRunbookId);
            when(runbookQueryService.getEntitiesByIds(organizationId, runbookIds))
                    .thenReturn(Map.of(firstRunbookId, first, secondRunbookId, second));

            // Act: the IDs are checked.
            List<Runbook> runbooks = validator.ensureRunbooksUsable(organizationId, runbookIds);

            // Assert: the runbooks come back in request order.
            assertThat(runbooks).containsExactly(second, first);
        }

        @Test
        @DisplayName("A runbook named twice is refused with 422 naming it once, before any runbook is read")
        void runbookNamedTwice_isRefusedBeforeAnyRead() {
            // Arrange: the same runbook appears three times, another once.
            UUID repeatedRunbookId = UUID.randomUUID();
            List<UUID> runbookIds = List.of(repeatedRunbookId, UUID.randomUUID(), repeatedRunbookId,
                    repeatedRunbookId);

            // Act and Assert: the IDs are refused with GEN_VAL_001 on runbookIds, naming the runbook once.
            assertThatThrownBy(() -> validator.ensureRunbooksUsable(organizationId, runbookIds))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionValidationError.VALIDATION.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("runbookIds", List.of(repeatedRunbookId));
                    });
            verifyNoInteractions(runbookQueryService);
        }

        @Test
        @DisplayName("A runbook that is no live runbook of the organization is refused with 422 naming it")
        void foreignOrDeletedRunbook_isRefusedNamingIt() {
            // Arrange: of two runbooks, only the first is a live runbook of the organization.
            UUID liveRunbookId = UUID.randomUUID();
            UUID foreignRunbookId = UUID.randomUUID();
            List<UUID> runbookIds = List.of(liveRunbookId, foreignRunbookId);
            when(runbookQueryService.getEntitiesByIds(eq(organizationId), eq(runbookIds)))
                    .thenReturn(Map.of(liveRunbookId, runbook(liveRunbookId)));

            // Act and Assert: the IDs are refused with KAZ_VAL_095 naming only the foreign runbook.
            assertThatThrownBy(() -> validator.ensureRunbooksUsable(organizationId, runbookIds))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("runbookIds", List.of(foreignRunbookId));
                    });
        }
    }

    @Nested
    @DisplayName("Checking that a playbook may be deleted")
    class EnsureDeletable {

        @Test
        @DisplayName("A playbook no open ticket is worked by may be deleted")
        void noOpenTicket_isAccepted() {
            // Arrange: no open incident or drill names the playbook.
            Playbook storedPlaybook = storedPlaybookAtVersion(0);

            // Act and Assert: the delete is not refused.
            assertThatCode(() -> validator.ensureDeletable(storedPlaybook, List.of(), List.of()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A playbook an open ticket is worked by is refused with 409 naming the ticket keys")
        void openTickets_areRefusedNamingTheirKeys() {
            // Arrange: an open incident and an open drill name the playbook.
            Playbook storedPlaybook = storedPlaybookAtVersion(0);

            // Act and Assert: the delete is refused with KAZ_STA_042 naming both tickets.
            assertThatThrownBy(() -> validator.ensureDeletable(storedPlaybook, List.of("OPS-4", "OPS-9"), List.of()))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("ticketKeys", List.of("OPS-4", "OPS-9"));
                    });
        }

        @Test
        @DisplayName("A playbook an alert route uses is refused with 409 naming the routes' system keys")
        void alertRoutes_areRefusedNamingTheirSystemKeys() {
            // Arrange: no open ticket, but an alert route names the playbook.
            Playbook storedPlaybook = storedPlaybookAtVersion(0);

            // Act and Assert: the delete is refused with KAZ_STA_042 naming the route and no tickets.
            assertThatThrownBy(() -> validator.ensureDeletable(storedPlaybook, List.of(), List.of("kagi")))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("alertRouteSystemKeys", List.of("kagi"))
                                .containsEntry("ticketKeys", List.of());
                    });
        }
    }

    @Nested
    @DisplayName("Checking the controls a playbook implements")
    class EnsureControlsCanBeLinked {

        /**
         * Controls of the organization are returned, and an ID named twice is asked for once.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("Controls of the organization are linked, and a control named twice counts once")
        void controlsOfTheOrganization_areReturnedOnce() {
            // Arrange: the request names one control twice and the organization has it.
            UUID controlId = UUID.randomUUID();
            ComplianceControl control = ComplianceControl.builder().id(controlId).organizationId(organizationId)
                    .build();
            Set<UUID> askedOnce = new LinkedHashSet<>();
            askedOnce.add(controlId);
            when(controlQueryService.getEntitiesByIds(organizationId, askedOnce)).thenReturn(List.of(control));

            // Act: the controls are checked.
            List<ComplianceControl> controls = validator.ensureControlsCanBeLinked(organizationId,
                    List.of(controlId, controlId));

            // Assert: the control is linked once.
            assertThat(controls).containsExactly(control);
        }

        /**
         * A control the organization does not have refuses the write and is named in the error values.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A control of another organization refuses the write with KAZ_VAL_108 and names its ID")
        void foreignControl_isRefusedAndNamed() {
            // Arrange: the named control is no control of the organization.
            UUID foreignControlId = UUID.randomUUID();
            Set<UUID> asked = new LinkedHashSet<>();
            asked.add(foreignControlId);
            when(controlQueryService.getEntitiesByIds(organizationId, asked)).thenReturn(List.of());

            // Act and Assert: the write is refused, naming the control.
            assertThatThrownBy(() -> validator.ensureControlsCanBeLinked(organizationId, List.of(foreignControlId)))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_CONTROL_NOT_FOUND.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("controlIds", List.of(foreignControlId));
                    });
        }
    }
}
