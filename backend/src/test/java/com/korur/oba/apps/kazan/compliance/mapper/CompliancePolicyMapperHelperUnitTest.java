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
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

/**
 * Purpose:
 * Pins how {@link CompliancePolicyMapperHelper} resolves the control IDs of a policy
 * write and changes the policy's control set.
 *
 * Bigger picture:
 * A policy backs exactly the controls the admin picked: links that stay are kept, a
 * refused list leaves the links as they were, and the counts feed the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Linking a policy to the controls it backs")
class CompliancePolicyMapperHelperUnitTest {

    // The organization that owns the policy.
    private final UUID organizationId = UUID.randomUUID();

    // Loads the requested controls and refuses foreign IDs.
    @Mock
    private CompliancePolicyValidator policyValidator;

    // The real link set rule, so a replace changes the set the tests read back.
    @Spy
    private ComplianceLinkSetReplacer linkSetReplacer = new ComplianceLinkSetReplacer();

    // The helper under test, over the mocked validator.
    @InjectMocks
    private CompliancePolicyMapperHelper helper;

    // The policy, without links before each test.
    private CompliancePolicy policy;

    /**
     * Purpose:
     * Builds a policy of the organization without links.
     *
     * Bigger picture:
     * Each test adds only the links it needs, so it shows exactly what the helper changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        policy = CompliancePolicy.builder().id(UUID.randomUUID()).organizationId(organizationId).build();
    }

    /**
     * Purpose:
     * Builds a control with a random ID.
     *
     * Bigger picture:
     * Links are matched by ID, so each control needs its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the control
     */
    private static ComplianceControl aControl() {
        return ComplianceControl.builder().id(UUID.randomUUID()).build();
    }

    /**
     * Purpose:
     * Pins how a policy control replace changes the controls the policy backs.
     *
     * Bigger picture:
     * The create and the update of a policy both set its controls through this call.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Replacing the controls a policy backs")
    class ReplaceControls {

        /**
         * Purpose:
         * Checks that a replace drops the unwanted control, keeps the wanted one, adds the new one and counts both.
         *
         * Bigger picture:
         * A kept link must not be rewritten, and the counts are what the audit log records.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("The policy then backs exactly the picked controls, keeping a link it already had, and both counts are reported")
        void unwantedControlDroppedAndNewOneAdded_keepsTheStayingLinkAndCountsBoth() {
            // Arrange
            // The policy backs one control the admin drops and one the admin keeps.
            ComplianceControl dropped = aControl();
            ComplianceControl kept = aControl();
            policy.getControls().add(dropped);
            policy.getControls().add(kept);
            // The admin asks for the kept one and a new one, and both are controls of the organization.
            ComplianceControl added = aControl();
            List<UUID> requestedControls = List.of(kept.getId(), added.getId());
            when(policyValidator.ensureControlsExist(organizationId, requestedControls))
                    .thenReturn(List.of(kept, added));

            // Act: the admin saves the policy with the new control list.
            ComplianceLinkReplacementInternal<ComplianceControl> controlChange = helper.replaceControls(organizationId,
                    policy, requestedControls);

            // Assert: one link was added and one removed, and the policy backs the kept and the new control.
            assertThat(controlChange.added()).isEqualTo(1);
            assertThat(controlChange.removed()).isEqualTo(1);
            assertThat(policy.getControls()).containsExactlyInAnyOrder(kept, added);
        }

        /**
         * Purpose:
         * Checks that a foreign control ID reaches the caller as the validator's error and no link changes.
         *
         * Bigger picture:
         * A policy must never back another organization's control, and a refused write must leave the links as
         * they were.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A list with another organization's control is refused with the check's error and changes no link")
        void foreignControl_isRefusedAndChangesNoLink() {
            // Arrange
            // The policy backs one control.
            ComplianceControl linked = aControl();
            policy.getControls().add(linked);
            // The check refuses the requested control as foreign.
            List<UUID> requestedControls = List.of(UUID.randomUUID());
            ValidationException refusal = new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND, Map.of());
            when(policyValidator.ensureControlsExist(organizationId, requestedControls)).thenThrow(refusal);

            // Act and Assert: the save fails with the check's error, and the policy still backs its one control.
            assertThatThrownBy(() -> helper.replaceControls(organizationId, policy, requestedControls))
                    .isSameAs(refusal);
            assertThat(policy.getControls()).containsExactly(linked);
        }
    }
}
