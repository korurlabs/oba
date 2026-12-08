package com.korur.oba.apps.kazan.compliance.validator;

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
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the playbook rules: a lookup never leaks another organization's playbook, an update must be based on the
 * stored version, and a playbook that drills or vulnerabilities use cannot be deleted.
 *
 * Bigger picture:
 * A playbook is the written answer to an incident that drills rehearse and vulnerabilities point at; the validator
 * keeps these rules in one place, so the playbook services only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Playbook rules of the compliance register")
class CompliancePlaybookValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The playbook every lookup asks for.
    private final UUID playbookId = UUID.randomUUID();

    // Answers the playbook lookups, scoped to the organization.
    @Mock
    private CompliancePlaybookRepository playbookRepository;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private CompliancePlaybookValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CompliancePlaybookValidator(playbookRepository, loggingService);
    }

    private CompliancePlaybook storedPlaybookAtVersion(long version) {
        return CompliancePlaybook.builder().id(playbookId).organizationId(organizationId).version(version).build();
    }

    private static String codeOf(Throwable exception) {
        return ((ApplicationException) exception).getErrorCode();
    }

    @Nested
    @DisplayName("Looking up one playbook of the organization")
    class EnsurePlaybookExists {

        @Test
        @DisplayName("A playbook of the organization is returned as stored")
        void playbookOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the playbook.
            CompliancePlaybook storedPlaybook = storedPlaybookAtVersion(0);
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.of(storedPlaybook));

            // Act: a playbook endpoint looks the playbook up.
            CompliancePlaybook foundPlaybook = validator.ensurePlaybookExists(organizationId, playbookId);

            // Assert: the stored playbook comes back.
            assertThat(foundPlaybook).isSameAs(storedPlaybook);
        }

        @Test
        @DisplayName("A playbook the organization does not own reads as missing")
        void playbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live playbook with the ID.
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the playbook code.
            assertThatThrownBy(() -> validator.ensurePlaybookExists(organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.NOT_COMPLIANCE_PLAYBOOK_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Checking the version an update is based on")
    class EnsureVersion {

        @Test
        @DisplayName("An update based on the stored version may go through")
        void storedVersion_isAccepted() {
            // Arrange: the playbook is stored at version 3.
            CompliancePlaybook storedPlaybook = storedPlaybookAtVersion(3);

            // Act and Assert: the client read version 3, so nothing is refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedPlaybook, 3)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update based on an older version is refused with the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: someone saved the playbook after the client read version 2.
            CompliancePlaybook storedPlaybook = storedPlaybookAtVersion(3);

            // Act and Assert: the update is refused with 409 and the stored version to reload.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedPlaybook, 2))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_VERSION_OUTDATED.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("version", 3L)
                                .containsEntry("playbookId", playbookId.toString());
                    });
        }
    }

    @Nested
    @DisplayName("Checking that a playbook can be deleted")
    class EnsureDeletable {

        @Test
        @DisplayName("A playbook nothing uses can be deleted")
        void unusedPlaybook_isDeletable() {
            // Arrange: no drill and no vulnerability names the playbook.
            CompliancePlaybook storedPlaybook = storedPlaybookAtVersion(0);

            // Act and Assert: the delete is not refused.
            assertThatCode(() -> validator.ensureDeletable(storedPlaybook, new ArrayList<>(), new ArrayList<>()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A playbook vulnerabilities name is refused with their keys")
        void playbookNamedByVulnerabilities_isRefusedWithTheirKeys() {
            // Arrange: two vulnerabilities name the playbook.
            CompliancePlaybook storedPlaybook = storedPlaybookAtVersion(0);
            List<String> vulnerabilityKeys = List.of("KVE-01", "KVE-04");

            // Act and Assert: the delete is refused with 409 naming both vulnerabilities and no drill.
            assertThatThrownBy(() -> validator.ensureDeletable(storedPlaybook, new ArrayList<>(), vulnerabilityKeys))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_IN_USE.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("vulnerabilityKeys", vulnerabilityKeys)
                                .containsEntry("drillKeys", List.of());
                    });
        }

        @Test
        @DisplayName("A playbook drills rehearse is refused with their keys")
        void playbookRehearsedByDrills_isRefusedWithTheirKeys() {
            // Arrange: one drill rehearses the playbook.
            CompliancePlaybook storedPlaybook = storedPlaybookAtVersion(0);
            List<String> drillKeys = List.of("KDRL-02");

            // Act and Assert: the delete is refused with 409 naming the drill.
            assertThatThrownBy(() -> validator.ensureDeletable(storedPlaybook, drillKeys, new ArrayList<>()))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry("drillKeys", drillKeys));
        }
    }
}
