package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins how {@link ComplianceRiskLinkValidator} decides which vulnerabilities a risk may cite.
 *
 * Bigger picture:
 * The risk-to-vulnerability join table carries no organization, so this check alone keeps a risk from citing a
 * vulnerability of another organization or a deleted one, and its refusal must name the wrong IDs for the client.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskLinkValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // Answers which live vulnerabilities of the organization exist among the requested IDs.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Answers which of the requested controls belong to the organization.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Takes the refusal log, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, over the mocked control and vulnerability reads.
    @InjectMocks
    private ComplianceRiskLinkValidator validator;

    /**
     * Purpose:
     * Pins the rules of {@link ComplianceRiskLinkValidator#ensureVulnerabilitiesExist}.
     *
     * Bigger picture:
     * Every risk update that sets vulnerabilities passes this check before a link changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the vulnerabilities a risk should cite")
    class EnsureVulnerabilitiesExist {

        /**
         * Purpose:
         * Pins that live vulnerabilities of the organization are accepted and returned as read.
         *
         * Bigger picture:
         * The caller links exactly what the check returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Live vulnerabilities of the organization are accepted and returned")
        void liveVulnerabilities_areAcceptedAndReturned() {
            // Arrange
            // The organization has two live vulnerabilities, and the admin asks for both.
            Vulnerability first = aVulnerability();
            Vulnerability second = aVulnerability();
            Set<UUID> requestedVulnerabilities = new LinkedHashSet<>(List.of(first.getId(), second.getId()));
            when(vulnerabilityQueryService.getEntitiesByIds(organizationId, requestedVulnerabilities))
                    .thenReturn(List.of(first, second));

            // Act: the risk update checks the requested vulnerabilities.
            List<Vulnerability> citedVulnerabilities = validator.ensureVulnerabilitiesExist(organizationId,
                    List.of(first.getId(), second.getId()));

            // Assert: both vulnerabilities come back in the order they were read.
            assertThat(citedVulnerabilities).containsExactly(first, second);
        }

        /**
         * Purpose:
         * Pins that an ID named twice is looked up once and does not count as missing.
         *
         * Bigger picture:
         * A repeated ID in a request is harmless, so it must not turn a valid save into a refusal.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A vulnerability named twice is looked up once and accepted")
        void vulnerabilityNamedTwice_isLookedUpOnceAndAccepted() {
            // Arrange
            // The organization has one live vulnerability, which the request names twice.
            Vulnerability vulnerability = aVulnerability();
            when(vulnerabilityQueryService.getEntitiesByIds(organizationId, Set.of(vulnerability.getId())))
                    .thenReturn(List.of(vulnerability));

            // Act: the risk update checks the requested vulnerabilities.
            List<Vulnerability> citedVulnerabilities = validator.ensureVulnerabilitiesExist(organizationId,
                    List.of(vulnerability.getId(), vulnerability.getId()));

            // Assert: the vulnerability comes back once, from a lookup of the one ID.
            assertThat(citedVulnerabilities).containsExactly(vulnerability);
            verify(vulnerabilityQueryService).getEntitiesByIds(organizationId, Set.of(vulnerability.getId()));
        }

        /**
         * Purpose:
         * Pins that an empty list is accepted without a lookup.
         *
         * Bigger picture:
         * An empty list unlinks every vulnerability, so there is nothing to check.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty list is accepted without asking the vulnerability register")
        void emptyList_isAcceptedWithoutALookup() {
            // Act: the risk update checks an empty list.
            List<Vulnerability> citedVulnerabilities = validator.ensureVulnerabilitiesExist(organizationId,
                    List.of());

            // Assert: nothing comes back, and the vulnerability register was not asked.
            assertThat(citedVulnerabilities).isEmpty();
            verifyNoInteractions(vulnerabilityQueryService);
        }

        /**
         * Purpose:
         * Pins that an ID that is no live vulnerability of the organization is refused, naming only that ID.
         *
         * Bigger picture:
         * A deleted, unknown and foreign vulnerability all read as missing, so the client marks the wrong one and
         * learns nothing about other organizations.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A vulnerability that is not live in the organization is refused with KAZ_VAL_071 naming it")
        void vulnerabilityNotLiveInTheOrganization_isRefusedNamingIt() {
            // Arrange
            // The organization has one live vulnerability; the request also names one it does not have.
            Vulnerability live = aVulnerability();
            UUID missing = UUID.randomUUID();
            Set<UUID> requestedVulnerabilities = new LinkedHashSet<>(List.of(live.getId(), missing));
            when(vulnerabilityQueryService.getEntitiesByIds(organizationId, requestedVulnerabilities))
                    .thenReturn(List.of(live));

            // Act and Assert: the check refuses with the risk vulnerability code and names only the missing ID.
            assertThatThrownBy(() -> validator.ensureVulnerabilitiesExist(organizationId,
                    List.of(live.getId(), missing)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo(
                                ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND.getCode());
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, List.of(missing)));
                    });
        }
    }

    /**
     * Purpose:
     * Pins the rules of {@link ComplianceRiskLinkValidator#ensureControlsExist}.
     *
     * Bigger picture:
     * Every risk update passes this check before its control links change, so a risk never cites a control of
     * another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Checking the controls a risk should be treated by")
    class EnsureControlsExist {

        /**
         * Purpose:
         * Pins that controls of the organization are accepted and returned as read.
         *
         * Bigger picture:
         * The caller links exactly what the check returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("Controls of the organization are accepted and returned")
        void controlsOfTheOrganization_areAcceptedAndReturned() {
            // Arrange: the organization has two controls, and the admin asks for both.
            ComplianceControl first = aControl();
            ComplianceControl second = aControl();
            Set<UUID> requestedControls = new LinkedHashSet<>(List.of(first.getId(), second.getId()));
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, requestedControls))
                    .thenReturn(List.of(first, second));

            // Act: the risk update checks the requested controls.
            List<ComplianceControl> citedControls = validator.ensureControlsExist(organizationId,
                    List.of(first.getId(), second.getId()));

            // Assert: both controls come back in the order they were read.
            assertThat(citedControls).containsExactly(first, second);
        }

        /**
         * Purpose:
         * Pins that an ID named twice is looked up once and does not count as missing.
         *
         * Bigger picture:
         * A repeated ID in a request is harmless, so it must not turn a valid save into a refusal.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A control named twice is looked up once and accepted")
        void controlNamedTwice_isLookedUpOnceAndAccepted() {
            // Arrange: the organization has one control, which the request names twice.
            ComplianceControl control = aControl();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    Set.of(control.getId()))).thenReturn(List.of(control));

            // Act: the risk update checks the requested controls.
            List<ComplianceControl> citedControls = validator.ensureControlsExist(organizationId,
                    List.of(control.getId(), control.getId()));

            // Assert: the control comes back once, from a lookup of the one ID.
            assertThat(citedControls).containsExactly(control);
            verify(controlRepository).findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    Set.of(control.getId()));
        }

        /**
         * Purpose:
         * Pins that an empty list is accepted without a lookup.
         *
         * Bigger picture:
         * An empty list unlinks every control, so there is nothing to check.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An empty list is accepted without asking the control repository")
        void emptyList_isAcceptedWithoutALookup() {
            // Act: the risk update checks an empty list.
            List<ComplianceControl> citedControls = validator.ensureControlsExist(organizationId, List.of());

            // Assert: nothing comes back, and the repository was not asked.
            assertThat(citedControls).isEmpty();
            verifyNoInteractions(controlRepository);
        }

        /**
         * Purpose:
         * Pins that IDs that are no control of the organization are refused, naming exactly those IDs.
         *
         * Bigger picture:
         * An unknown and a foreign control both read as missing, so the client marks the wrong ones and learns nothing about other organizations.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A control that is unknown or of another organization is refused with KAZ_VAL_076 naming it")
        void unknownOrForeignControls_areRefusedNamingThem() {
            // Arrange: the organization has one control; the request also names two it does not have.
            ComplianceControl known = aControl();
            UUID firstMissing = UUID.randomUUID();
            UUID secondMissing = UUID.randomUUID();
            Set<UUID> requestedControls = new LinkedHashSet<>(List.of(firstMissing, known.getId(), secondMissing));
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, requestedControls))
                    .thenReturn(List.of(known));

            // Act and Assert: the check refuses with the control code and names only the two missing IDs.
            assertThatThrownBy(() -> validator.ensureControlsExist(organizationId,
                    List.of(firstMissing, known.getId(), secondMissing)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo(
                                ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND.getCode());
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceRiskConstant.FIELD_CONTROL_IDS, List.of(firstMissing, secondMissing)));
                    });
        }
    }

    /**
     * Purpose:
     * Builds a control with its own ID.
     *
     * Bigger picture:
     * The check compares controls by ID only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return the control
     */
    private static ComplianceControl aControl() {
        return ComplianceControl.builder().id(UUID.randomUUID()).build();
    }

    /**
     * Purpose:
     * Builds a vulnerability with its own ID.
     *
     * Bigger picture:
     * The check compares vulnerabilities by ID only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the vulnerability
     */
    private static Vulnerability aVulnerability() {
        return Vulnerability.builder().id(UUID.randomUUID()).build();
    }
}
