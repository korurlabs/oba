package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

/**
 * Purpose:
 * Pins how {@link ComplianceEvidenceMapperHelper} resolves the control IDs of an
 * evidence control replace and changes the evidence's control set.
 *
 * Bigger picture:
 * The evidence control endpoint relies on this helper to keep the links that stay, to
 * pass every validator refusal on unchanged and to report how many links it added and
 * removed, which the service logs for the audit trail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Linking evidence to the controls it proves")
class ComplianceEvidenceMapperHelperUnitTest {

    // The organization that owns the evidence.
    private final UUID organizationId = UUID.randomUUID();

    // Loads the requested controls and refuses foreign IDs.
    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

    // The real link set rule, so a replace changes the sets the tests read back.
    @Spy
    private ComplianceLinkSetReplacer linkSetReplacer = new ComplianceLinkSetReplacer();

    // The helper under test, over the mocked validator.
    @InjectMocks
    private ComplianceEvidenceMapperHelper helper;

    // The evidence, without links before each test.
    private ComplianceEvidence evidence;

    /**
     * Purpose:
     * Builds an evidence item of the organization without links.
     *
     * Bigger picture:
     * Each test adds only the links it needs, so it shows exactly what the helper changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).organizationId(organizationId).build();
    }

    /**
     * Purpose:
     * Pins how an evidence control replace changes the controls the evidence proves.
     *
     * Bigger picture:
     * Evidence proves exactly the controls the admin picked, so the links must follow the list and a refused list
     * must leave the evidence as it was.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Replacing the controls an evidence item proves")
    class ReplaceControls {

        /**
         * Purpose:
         * Checks that a control replace drops the unwanted control, keeps the wanted one matched by ID, adds the new
         * one and returns the linked controls with both counts.
         *
         * Bigger picture:
         * Evidence proves exactly the controls the admin picked, and a kept link must not be rewritten.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The evidence then proves exactly the picked controls, keeping a link it already had, and both counts are reported")
        void unwantedControlDroppedAndNewOneAdded_keepsTheStayingLinkAndCountsBoth() {
            // Arrange
            // The evidence proves one control the admin drops and one the admin keeps.
            ComplianceControl dropped = aControl();
            ComplianceControl kept = aControl();
            evidence.getControls().add(dropped);
            evidence.getControls().add(kept);
            // The admin asks for the kept one and a new one, and both are controls of the organization.
            ComplianceControl keptAsRead = ComplianceControl.builder().id(kept.getId()).build();
            ComplianceControl added = aControl();
            List<UUID> requestedControls = List.of(kept.getId(), added.getId());
            when(evidenceValidator.ensureControlsExist(organizationId, requestedControls))
                    .thenReturn(List.of(keptAsRead, added));

            // Act: the admin saves the evidence with the new control list.
            ComplianceLinkReplacementInternal<ComplianceControl> controlChange = helper.replaceControls(organizationId,
                    evidence, requestedControls);

            // Assert: one link was added and one removed, and the evidence proves the kept and the new control.
            assertThat(controlChange.linked()).containsExactly(keptAsRead, added);
            assertThat(controlChange.added()).isEqualTo(1);
            assertThat(controlChange.removed()).isEqualTo(1);
            assertThat(evidence.getControls()).containsExactlyInAnyOrder(kept, added);
        }

        /**
         * Purpose:
         * Checks that an empty list unlinks every control and counts each removal.
         *
         * Bigger picture:
         * An admin who unticks every control must leave the evidence proving nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty list unlinks every control the evidence proved and counts each removal")
        void emptyList_unlinksEveryControl() {
            // Arrange
            // The evidence proves two controls, and the picked list is empty.
            evidence.getControls().add(aControl());
            evidence.getControls().add(aControl());
            when(evidenceValidator.ensureControlsExist(organizationId, List.of())).thenReturn(List.of());

            // Act: the admin saves the evidence with no control.
            ComplianceLinkReplacementInternal<ComplianceControl> controlChange = helper.replaceControls(organizationId,
                    evidence, List.of());

            // Assert: nothing was added, both links were removed and the evidence proves nothing.
            assertThat(controlChange.added()).isZero();
            assertThat(controlChange.removed()).isEqualTo(2);
            assertThat(evidence.getControls()).isEmpty();
        }

        /**
         * Purpose:
         * Checks that a foreign control ID reaches the caller as the validator's error and no link changes.
         *
         * Bigger picture:
         * Evidence must never prove another organization's control, and a refused replace must leave the links as
         * they were.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A list with another organization's control is refused with the check's error and changes no link")
        void foreignControl_isRefusedAndChangesNoLink() {
            // Arrange
            // The evidence proves one control.
            ComplianceControl linked = aControl();
            evidence.getControls().add(linked);
            // The check refuses the requested control as foreign.
            List<UUID> requestedControls = List.of(UUID.randomUUID());
            ValidationException refusal = new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND, Map.of());
            when(evidenceValidator.ensureControlsExist(organizationId, requestedControls)).thenThrow(refusal);

            // Act and Assert: the save fails with the check's own error.
            assertThatThrownBy(() -> helper.replaceControls(organizationId, evidence, requestedControls))
                    .isInstanceOf(ValidationException.class)
                    .isSameAs(refusal);

            // Assert: the evidence still proves the control it had.
            assertThat(evidence.getControls()).containsExactly(linked);
        }
    }

    /**
     * Purpose:
     * Builds a control with its own ID.
     *
     * Bigger picture:
     * The helper matches links by ID only, so an ID is all a control needs here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the control
     */
    private static ComplianceControl aControl() {
        return ComplianceControl.builder().id(UUID.randomUUID()).build();
    }
}
