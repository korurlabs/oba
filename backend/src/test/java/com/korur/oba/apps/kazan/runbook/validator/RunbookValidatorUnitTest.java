package com.korur.oba.apps.kazan.runbook.validator;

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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.repository.RunbookRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the runbook rules: a lookup never leaks another organization's runbook, an update must be based on the
 * stored version, and a runbook that open drill tickets or vulnerabilities use cannot be deleted.
 *
 * Bigger picture:
 * A runbook is the written answer to an incident that drill tickets perform and vulnerabilities point at; the
 * validator keeps these rules in one place, so the runbook services only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Runbook rules")
class RunbookValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The runbook every lookup asks for.
    private final UUID runbookId = UUID.randomUUID();

    // Answers the runbook lookups, scoped to the organization.
    @Mock
    private RunbookRepository runbookRepository;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private RunbookValidator validator;

    @BeforeEach
    void setUp() {
        validator = new RunbookValidator(runbookRepository, loggingService);
    }

    private Runbook storedRunbookAtVersion(long version) {
        return Runbook.builder().id(runbookId).organizationId(organizationId).version(version).build();
    }

    private static String codeOf(Throwable exception) {
        return ((ApplicationException) exception).getErrorCode();
    }

    @Nested
    @DisplayName("Looking up one runbook of the organization")
    class EnsureRunbookExists {

        @Test
        @DisplayName("A runbook of the organization is returned as stored")
        void runbookOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the runbook.
            Runbook storedRunbook = storedRunbookAtVersion(0);
            when(runbookRepository.findByIdAndOrganizationId(runbookId, organizationId))
                    .thenReturn(Optional.of(storedRunbook));

            // Act: a runbook endpoint looks the runbook up.
            Runbook foundRunbook = validator.ensureRunbookExists(organizationId, runbookId);

            // Assert: the stored runbook comes back.
            assertThat(foundRunbook).isSameAs(storedRunbook);
        }

        @Test
        @DisplayName("A runbook the organization does not own reads as missing")
        void runbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live runbook with the ID.
            when(runbookRepository.findByIdAndOrganizationId(runbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the runbook code.
            assertThatThrownBy(() -> validator.ensureRunbookExists(organizationId, runbookId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.NOT_RUNBOOK_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Locking one runbook of the organization for an edit")
    class EnsureRunbookExistsForUpdate {

        @Test
        @DisplayName("A runbook of the organization is returned from the locked lookup")
        void runbookOfTheOrganization_isReturnedLocked() {
            // Arrange: the organization owns the runbook, answered by the locked lookup.
            Runbook storedRunbook = storedRunbookAtVersion(0);
            when(runbookRepository.findByIdAndOrganizationIdForUpdate(runbookId, organizationId))
                    .thenReturn(Optional.of(storedRunbook));

            // Act: an edit locks the runbook.
            Runbook foundRunbook = validator.ensureRunbookExistsForUpdate(organizationId, runbookId);

            // Assert: the stored runbook comes back.
            assertThat(foundRunbook).isSameAs(storedRunbook);
        }

        @Test
        @DisplayName("A runbook the organization does not own reads as missing under the lock too")
        void runbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live runbook with the ID.
            when(runbookRepository.findByIdAndOrganizationIdForUpdate(runbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the runbook code.
            assertThatThrownBy(() -> validator.ensureRunbookExistsForUpdate(organizationId, runbookId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.NOT_RUNBOOK_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Checking the version an update is based on")
    class EnsureVersion {

        @Test
        @DisplayName("An update based on the stored version may go through")
        void storedVersion_isAccepted() {
            // Arrange: the runbook is stored at version 3.
            Runbook storedRunbook = storedRunbookAtVersion(3);

            // Act and Assert: the client read version 3, so nothing is refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedRunbook, 3)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update based on an older version is refused with the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: someone saved the runbook after the client read version 2.
            Runbook storedRunbook = storedRunbookAtVersion(3);

            // Act and Assert: the update is refused with 409 and the stored version to reload.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedRunbook, 2))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_VERSION_OUTDATED.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("version", 3L)
                                .containsEntry("runbookId", runbookId.toString());
                    });
        }
    }

    @Nested
    @DisplayName("Checking that a runbook can be deleted")
    class EnsureDeletable {

        @Test
        @DisplayName("A runbook nothing uses can be deleted")
        void unusedRunbook_isDeletable() {
            // Arrange: no drill ticket, vulnerability or playbook names the runbook.
            Runbook storedRunbook = storedRunbookAtVersion(0);

            // Act and Assert: the delete is not refused.
            assertThatCode(() -> validator.ensureDeletable(storedRunbook, new ArrayList<>(), new ArrayList<>(),
                    new ArrayList<>()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A runbook vulnerabilities name is refused with their keys")
        void runbookNamedByVulnerabilities_isRefusedWithTheirKeys() {
            // Arrange: two vulnerabilities name the runbook.
            Runbook storedRunbook = storedRunbookAtVersion(0);
            List<String> vulnerabilityKeys = List.of("KVE-01", "KVE-04");

            // Act and Assert: the delete is refused with 409 naming both vulnerabilities and no drill ticket.
            assertThatThrownBy(() -> validator.ensureDeletable(storedRunbook, new ArrayList<>(), vulnerabilityKeys,
                    new ArrayList<>()))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("vulnerabilityKeys", vulnerabilityKeys)
                                .containsEntry("ticketKeys", List.of());
                    });
        }

        @Test
        @DisplayName("A runbook playbooks list is refused with their playbook keys")
        void runbookListedByPlaybooks_isRefusedWithTheirKeys() {
            // Arrange: two playbooks list the runbook, and no drill ticket or vulnerability names it.
            Runbook storedRunbook = storedRunbookAtVersion(0);
            List<String> playbookKeys = List.of("KPBK-01", "KPBK-03");

            // Act and Assert: the delete is refused with 409 naming both playbooks.
            assertThatThrownBy(() -> validator.ensureDeletable(storedRunbook, new ArrayList<>(), new ArrayList<>(),
                    playbookKeys))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_RUNBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("playbookKeys", playbookKeys)
                                .containsEntry("ticketKeys", List.of())
                                .containsEntry("vulnerabilityKeys", List.of());
                    });
        }

        @Test
        @DisplayName("A runbook open drill tickets use is refused with their ticket keys")
        void runbookUsedByOpenDrillTickets_isRefusedWithTheirKeys() {
            // Arrange: one open drill ticket uses the runbook.
            Runbook storedRunbook = storedRunbookAtVersion(0);
            List<String> ticketKeys = List.of("OPS-02");

            // Act and Assert: the delete is refused with 409 naming the drill ticket.
            assertThatThrownBy(() -> validator.ensureDeletable(storedRunbook, ticketKeys, new ArrayList<>(),
                    new ArrayList<>()))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry("ticketKeys", ticketKeys));
        }
    }
}
