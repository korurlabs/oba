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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.enums.CompliancePolicyStatus;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the policy rules: a lookup never leaks another organization's policy, a stale
 * version is refused, each action needs its status, the review interval stays within one
 * to 36 months, and linked controls belong to the organization.
 *
 * Bigger picture:
 * The policy register is what an organization shows for ISO/IEC 27001 clause 5.2 and
 * control A.5.1; the validator keeps these rules in one place, so the policy services
 * only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Policy rules of the compliance register")
class CompliancePolicyValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The policy every lookup asks for.
    private final UUID policyId = UUID.randomUUID();

    // Answers the policy lookups, scoped to the organization.
    @Mock
    private CompliancePolicyRepository policyRepository;

    // Answers which controls belong to the organization.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, built in setUp.
    private CompliancePolicyValidator validator;

    /**
     * Purpose:
     * Builds the validator with its mocked repositories.
     *
     * Bigger picture:
     * Each test starts from a fresh validator, so no stubbing leaks between tests.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        validator = new CompliancePolicyValidator(policyRepository, controlRepository, loggingService);
    }

    /**
     * Purpose:
     * Checks that the exception carries the expected Kazan error code.
     *
     * Bigger picture:
     * Clients map the error code to their message, so each refusal must answer the code the API documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param exception the exception the validator threw
     * @param error the error whose code is expected
     */
    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    /**
     * Purpose:
     * Builds a policy of the organization in the given status at version 3.
     *
     * Bigger picture:
     * The status and version checks only read these two fields and the ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param status the status of the policy
     * @return the policy
     */
    private CompliancePolicy buildPolicy(CompliancePolicyStatus status) {
        return CompliancePolicy.builder().id(policyId).organizationId(organizationId).status(status).version(3L)
                .build();
    }

    /**
     * Purpose:
     * Groups the single policy lookup by ID within the organization.
     *
     * Bigger picture:
     * Every policy endpoint that names a policy starts with this lookup, so it decides whether another
     * organization's policy can leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Looking up one policy of the organization")
    class EnsurePolicyExists {

        /**
         * Purpose:
         * Checks that a policy of the organization is returned as stored.
         *
         * Bigger picture:
         * Callers work on the entity the lookup returns, so it must be the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A policy of the organization is returned as stored")
        void policyOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the policy.
            CompliancePolicy storedPolicy = buildPolicy(CompliancePolicyStatus.DRAFT);
            when(policyRepository.findByIdAndOrganizationId(policyId, organizationId))
                    .thenReturn(Optional.of(storedPolicy));

            // Act: a policy endpoint looks the policy up.
            CompliancePolicy foundPolicy = validator.ensurePolicyExists(organizationId, policyId);

            // Assert: the stored policy comes back.
            assertThat(foundPolicy).isSameAs(storedPolicy);
        }

        /**
         * Purpose:
         * Checks that a policy the organization does not own answers not found (KAZ_NOT_030).
         *
         * Bigger picture:
         * Answering not found instead of forbidden keeps another organization's policies invisible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A policy the organization does not own reads as missing")
        void policyOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live policy with the ID.
            when(policyRepository.findByIdAndOrganizationId(policyId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the policy code and names the ID.
            assertThatThrownBy(() -> validator.ensurePolicyExists(organizationId, policyId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.NOT_COMPLIANCE_POLICY_FOUND))
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry(CompliancePolicyConstant.FIELD_POLICY_ID, policyId));
        }
    }

    /**
     * Purpose:
     * Groups the optimistic lock check of a client write.
     *
     * Bigger picture:
     * Two admins editing the same policy must not overwrite each other unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Refusing a write based on an older version")
    class EnsureVersion {

        /**
         * Purpose:
         * Checks that the stored version passes.
         *
         * Bigger picture:
         * A client that read the latest state may write.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("The stored version passes")
        void storedVersion_passes() {
            // Arrange: the policy is stored at version 3.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.ACTIVE);

            // Act and Assert: version 3 passes.
            assertThatCode(() -> validator.ensureVersion(organizationId, policy, 3L)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an older version answers 409 (KAZ_STA_035) with the stored version.
         *
         * Bigger picture:
         * The stored version in the error values tells the client to reload.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An older version is refused with the stored one")
        void olderVersion_isRefusedWithTheStoredOne() {
            // Arrange: the policy is stored at version 3.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.ACTIVE);

            // Act and Assert: version 2 is refused and the stored version travels back.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, policy, 2L))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_VERSION_OUTDATED))
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry(CompliancePolicyConstant.FIELD_VERSION, 3L));
        }
    }

    /**
     * Purpose:
     * Groups the rule that a retired policy is read-only.
     *
     * Bigger picture:
     * Edit, review and link all call this check, so a retired policy keeps its record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Keeping a retired policy read-only")
    class EnsureNotRetired {

        /**
         * Purpose:
         * Checks that a draft and an active policy pass.
         *
         * Bigger picture:
         * Both may still be edited.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A draft and an active policy may change")
        void draftAndActive_pass() {
            // Arrange: a draft and an active policy.
            CompliancePolicy draft = buildPolicy(CompliancePolicyStatus.DRAFT);
            CompliancePolicy active = buildPolicy(CompliancePolicyStatus.ACTIVE);

            // Act and Assert: neither is refused.
            assertThatCode(() -> validator.ensureNotRetired(organizationId, draft)).doesNotThrowAnyException();
            assertThatCode(() -> validator.ensureNotRetired(organizationId, active)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a retired policy answers 409 (KAZ_STA_036).
         *
         * Bigger picture:
         * The record of what was in force is never rewritten.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A retired policy is refused")
        void retired_isRefused() {
            // Arrange: a retired policy.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.RETIRED);

            // Act and Assert: the change is refused with the retired code and the status.
            assertThatThrownBy(() -> validator.ensureNotRetired(organizationId, policy))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_RETIRED))
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry(CompliancePolicyConstant.FIELD_STATUS, CompliancePolicyStatus.RETIRED));
        }
    }

    /**
     * Purpose:
     * Groups the rule that only a draft is activated or deleted.
     *
     * Bigger picture:
     * A policy that was ever in force is retired, never deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Activating or deleting only a draft")
    class EnsureDraft {

        /**
         * Purpose:
         * Checks that a draft passes.
         *
         * Bigger picture:
         * A draft is the only policy that may be activated or deleted.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A draft passes")
        void draft_passes() {
            // Arrange: a draft.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.DRAFT);

            // Act and Assert: it passes.
            assertThatCode(() -> validator.ensureDraft(organizationId, policy)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an active policy answers 409 (KAZ_STA_037), so it can be neither activated again nor deleted.
         *
         * Bigger picture:
         * Deleting an active policy would erase what is in force.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An active policy is refused")
        void active_isRefused() {
            // Arrange: an active policy.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.ACTIVE);

            // Act and Assert: it is refused with the not-draft code.
            assertThatThrownBy(() -> validator.ensureDraft(organizationId, policy))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_NOT_DRAFT));
        }

        /**
         * Purpose:
         * Checks that a retired policy answers 409 (KAZ_STA_037).
         *
         * Bigger picture:
         * A retired policy stays on record; it is neither reactivated nor deleted.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A retired policy is refused")
        void retired_isRefused() {
            // Arrange: a retired policy.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.RETIRED);

            // Act and Assert: it is refused with the not-draft code.
            assertThatThrownBy(() -> validator.ensureDraft(organizationId, policy))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_NOT_DRAFT));
        }
    }

    /**
     * Purpose:
     * Groups the rule that only an active policy is reviewed or retired.
     *
     * Bigger picture:
     * Only a policy in force has a review cycle, and a draft is deleted instead of retired.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Reviewing or retiring only an active policy")
    class EnsureActive {

        /**
         * Purpose:
         * Checks that an active policy passes.
         *
         * Bigger picture:
         * An active policy may be reviewed or retired.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An active policy passes")
        void active_passes() {
            // Arrange: an active policy.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.ACTIVE);

            // Act and Assert: it passes.
            assertThatCode(() -> validator.ensureActive(organizationId, policy)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a draft answers 409 (KAZ_STA_038).
         *
         * Bigger picture:
         * A draft was never in force, so it is neither reviewed nor retired.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A draft is refused")
        void draft_isRefused() {
            // Arrange: a draft.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.DRAFT);

            // Act and Assert: it is refused with the not-active code and the status.
            assertThatThrownBy(() -> validator.ensureActive(organizationId, policy))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_NOT_ACTIVE))
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry(CompliancePolicyConstant.FIELD_STATUS, CompliancePolicyStatus.DRAFT));
        }

        /**
         * Purpose:
         * Checks that a retired policy answers 409 (KAZ_STA_038).
         *
         * Bigger picture:
         * Retirement is final, so a retired policy is not retired or reviewed again.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A retired policy is refused")
        void retired_isRefused() {
            // Arrange: a retired policy.
            CompliancePolicy policy = buildPolicy(CompliancePolicyStatus.RETIRED);

            // Act and Assert: it is refused with the not-active code.
            assertThatThrownBy(() -> validator.ensureActive(organizationId, policy))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_NOT_ACTIVE));
        }
    }

    /**
     * Purpose:
     * Groups the bounds of the review interval.
     *
     * Bigger picture:
     * The next review date is derived from the interval, so it must fit the column check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Keeping the review interval between 1 and 36 months")
    class EnsureReviewIntervalInRange {

        /**
         * Purpose:
         * Checks that both bounds pass.
         *
         * Bigger picture:
         * Monthly and three-yearly reviews are both allowed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("1 and 36 months pass")
        void bounds_pass() {
            // Act and Assert: the lowest and the highest interval pass.
            assertThatCode(() -> validator.ensureReviewIntervalInRange(1)).doesNotThrowAnyException();
            assertThatCode(() -> validator.ensureReviewIntervalInRange(36)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that 0 and 37 months answer 422 (KAZ_VAL_081).
         *
         * Bigger picture:
         * A policy is reviewed at least every three years and at most monthly.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("0 and 37 months are refused")
        void outsideBounds_isRefused() {
            // Act and Assert: just below and just above the bounds are refused with the interval code.
            assertThatThrownBy(() -> validator.ensureReviewIntervalInRange(0))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_REVIEW_INTERVAL_OUT_OF_RANGE));
            assertThatThrownBy(() -> validator.ensureReviewIntervalInRange(37))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_REVIEW_INTERVAL_OUT_OF_RANGE))
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .containsEntry(CompliancePolicyConstant.FIELD_REVIEW_INTERVAL, 37));
        }
    }

    /**
     * Purpose:
     * Groups the check that every linked control belongs to the organization.
     *
     * Bigger picture:
     * The join table does not check the organization, so this check keeps a policy from backing a foreign control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Linking only controls of the organization")
    class EnsureControlsExist {

        /**
         * Purpose:
         * Checks that no IDs return no controls without a query.
         *
         * Bigger picture:
         * A policy may back no control, which needs no lookup.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("No IDs return no controls without a query")
        void noIds_returnNoControlsWithoutAQuery() {
            // Act: the policy links no control.
            List<ComplianceControl> controls = validator.ensureControlsExist(organizationId, List.of());

            // Assert: nothing comes back and the repository is not asked.
            assertThat(controls).isEmpty();
            verifyNoInteractions(controlRepository);
        }

        /**
         * Purpose:
         * Checks that controls of the organization are returned, a duplicate ID counting once.
         *
         * Bigger picture:
         * The service links exactly the returned controls.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Controls of the organization are returned, duplicates counted once")
        void controlsOfTheOrganization_areReturned() {
            // Arrange: two controls of the organization, the first ID sent twice.
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            ComplianceControl first = ComplianceControl.builder().id(firstId).build();
            ComplianceControl second = ComplianceControl.builder().id(secondId).build();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    Set.of(firstId, secondId))).thenReturn(List.of(first, second));

            // Act: the policy links both controls.
            List<ComplianceControl> controls = validator.ensureControlsExist(organizationId,
                    List.of(firstId, secondId, firstId));

            // Assert: both controls come back.
            assertThat(controls).containsExactly(first, second);
        }

        /**
         * Purpose:
         * Checks that an ID that is no control of the organization answers 422 (KAZ_VAL_076) naming that ID.
         *
         * Bigger picture:
         * The client marks the wrong IDs from the error values.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A foreign control is refused and named")
        void foreignControl_isRefusedAndNamed() {
            // Arrange: one control of the organization and one unknown ID.
            UUID knownId = UUID.randomUUID();
            UUID foreignId = UUID.randomUUID();
            ComplianceControl known = ComplianceControl.builder().id(knownId).build();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    Set.of(knownId, foreignId))).thenReturn(List.of(known));

            // Act and Assert: the link is refused and only the unknown ID is named.
            assertThatThrownBy(() -> validator.ensureControlsExist(organizationId, List.of(knownId, foreignId)))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND))
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorValues())
                            .isEqualTo(Map.of(CompliancePolicyConstant.FIELD_CONTROL_IDS, List.of(foreignId))));
        }
    }
}
