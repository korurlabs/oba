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
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the policy rules: a lookup never leaks another organization's policy, a stale
 * version is refused, the owner is an active member, and linked controls belong to the
 * organization.
 *
 * Bigger picture:
 * The policy register is what an organization shows for ISO/IEC 27001 clause 5.2 and
 * control A.5.1; the validator keeps these rules in one place, so the policy services
 * only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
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

    // Answers the memberships of the organization, for the owner check.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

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
        validator = new CompliancePolicyValidator(policyRepository, controlRepository,
                organizationMemberQueryService, loggingService);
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
     * Builds a policy of the organization at version 3.
     *
     * Bigger picture:
     * The lookup and version checks only read the ID, the organization and the version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the policy
     */
    private CompliancePolicy buildPolicy() {
        return CompliancePolicy.builder().id(policyId).organizationId(organizationId).version(3L).build();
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
            CompliancePolicy storedPolicy = buildPolicy();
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
            CompliancePolicy policy = buildPolicy();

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
            CompliancePolicy policy = buildPolicy();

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

    /**
     * Purpose:
     * Groups the rule that the owner of a policy is a person with an active membership in the organization.
     *
     * Bigger picture:
     * ISO/IEC 27001 5.2 and A.5.1 expect a policy owned by someone accountable for it, which only a member of the
     * organization can be.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Nested
    @DisplayName("Checking the owner of a policy")
    class EnsureOwnerIsMember {

        /**
         * Purpose:
         * Checks that an active member may own a policy.
         *
         * Bigger picture:
         * The owner answers for the policy.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An active member may own a policy")
        void activeMember_isAccepted() {
            // Arrange: the owner is an active member.
            UUID ownerId = UUID.randomUUID();
            OrganizationMember member = OrganizationMember.builder().user(User.builder().id(ownerId).build())
                    .status(OrganizationMemberStatus.ACTIVE).build();
            when(organizationMemberQueryService.findMember(organizationId, ownerId)).thenReturn(Optional.of(member));

            // Act and Assert: the owner passes.
            assertThatCode(() -> validator.ensureOwnerIsMember(organizationId, ownerId)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a user without a membership here fails with KAZ_VAL_111 naming the owner.
         *
         * Bigger picture:
         * An unknown user reads the same as a member of another organization, so nothing outside the tenant leaks.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A user who is no member of the organization is refused as owner, naming the owner")
        void outsider_isRefusedNamingTheOwner() {
            // Arrange: the owner has no membership in the organization.
            UUID outsiderId = UUID.randomUUID();
            when(organizationMemberQueryService.findMember(organizationId, outsiderId)).thenReturn(Optional.empty());

            // Act and Assert: the owner is refused, named in the error values.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, outsiderId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_OWNER_NOT_MEMBER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(CompliancePolicyConstant.FIELD_OWNER_ID, outsiderId.toString()));
                    });
        }

        /**
         * Purpose:
         * Checks that a disabled member fails as owner with KAZ_VAL_111.
         *
         * Bigger picture:
         * A disabled membership counts as none, so someone who left cannot be named as the owner.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A disabled member is refused as owner")
        void disabledMember_isRefused() {
            // Arrange: the owner's membership is disabled.
            UUID disabledId = UUID.randomUUID();
            OrganizationMember disabled = OrganizationMember.builder().user(User.builder().id(disabledId).build())
                    .status(OrganizationMemberStatus.DISABLED).build();
            when(organizationMemberQueryService.findMember(organizationId, disabledId))
                    .thenReturn(Optional.of(disabled));

            // Act and Assert: the owner is refused.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, disabledId))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_OWNER_NOT_MEMBER));
        }

        /**
         * Purpose:
         * Checks that an agent with an active membership fails as owner with KAZ_VAL_111 naming it.
         *
         * Bigger picture:
         * The owner is accountable for the policy, which only a person can be.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An agent is refused as owner, naming it, even with an active membership")
        void activeAgent_isRefusedNamingTheOwner() {
            // Arrange: the owner is an agent with an active membership.
            UUID agentId = UUID.randomUUID();
            OrganizationMember agent = OrganizationMember.builder()
                    .user(User.builder().id(agentId).kind(UserKind.AGENT).build())
                    .status(OrganizationMemberStatus.ACTIVE).build();
            when(organizationMemberQueryService.findMember(organizationId, agentId)).thenReturn(Optional.of(agent));

            // Act and Assert: the agent is refused, named in the error values.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, agentId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_OWNER_NOT_MEMBER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(CompliancePolicyConstant.FIELD_OWNER_ID, agentId.toString()));
                    });
        }
    }
}
