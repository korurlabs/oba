package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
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
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceEvidenceMapperHelperUnitTest {

    // The organization that owns the evidence.
    private final UUID organizationId = UUID.randomUUID();

    // Loads the requested controls and refuses foreign IDs.
    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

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
     * Checks that a control replace drops the unwanted control, keeps the wanted one matched by ID, adds the new one
     * and returns the linked controls with both counts.
     *
     * Bigger picture:
     * Evidence proves exactly the controls the admin picked, and a kept link must not be rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceControls_swapsTheControlsAndCountsBoth() {
        ComplianceControl dropped = ComplianceControl.builder().id(UUID.randomUUID()).build();
        ComplianceControl kept = ComplianceControl.builder().id(UUID.randomUUID()).build();
        ComplianceControl keptCopy = ComplianceControl.builder().id(kept.getId()).build();
        ComplianceControl added = ComplianceControl.builder().id(UUID.randomUUID()).build();
        evidence.getControls().add(dropped);
        evidence.getControls().add(kept);
        when(evidenceValidator.ensureControlsExist(organizationId, List.of(kept.getId(), added.getId())))
                .thenReturn(List.of(keptCopy, added));

        ComplianceLinkReplacementInternal<ComplianceControl> change = helper.replaceControls(organizationId, evidence,
                List.of(kept.getId(), added.getId()));

        assertThat(change.linked()).containsExactly(keptCopy, added);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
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
     * @updated 2026-12-06
     */
    @Test
    void replaceControls_emptyList_unlinksEveryControl() {
        evidence.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
        evidence.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
        when(evidenceValidator.ensureControlsExist(organizationId, List.of())).thenReturn(List.of());

        ComplianceLinkReplacementInternal<ComplianceControl> change = helper.replaceControls(organizationId, evidence,
                List.of());

        assertThat(change.added()).isZero();
        assertThat(change.removed()).isEqualTo(2);
        assertThat(evidence.getControls()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a foreign control ID reaches the caller as the validator's error and no link changes.
     *
     * Bigger picture:
     * Evidence must never prove another organization's control, and a refused replace must leave the links as they
     * were.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceControls_foreignControl_passesTheValidatorErrorOnAndChangesNothing() {
        ComplianceControl linked = ComplianceControl.builder().id(UUID.randomUUID()).build();
        evidence.getControls().add(linked);
        UUID foreign = UUID.randomUUID();
        when(evidenceValidator.ensureControlsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> helper.replaceControls(organizationId, evidence, List.of(foreign)))
                .isInstanceOf(ValidationException.class);

        assertThat(evidence.getControls()).containsExactly(linked);
    }
}
