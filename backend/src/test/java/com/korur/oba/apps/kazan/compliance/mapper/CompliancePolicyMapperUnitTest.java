package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyOwnerResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Pins what {@link CompliancePolicyMapper} copies between policy requests, entities and
 * responses, and what it leaves to the command service.
 *
 * Bigger picture:
 * A client must never set a policy's key, number or version through a
 * body, and a list row must never carry the policy text.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
 */
@DisplayName("Mapping compliance policies")
class CompliancePolicyMapperUnitTest {

    // The generated mapper needs no Spring context, so the test builds it directly.
    private final CompliancePolicyMapper policyMapper = new CompliancePolicyMapperImpl();

    /**
     * Purpose:
     * Builds a stored policy with its key and version.
     *
     * Bigger picture:
     * A stored policy carries the key, number and version an edit must keep.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the policy KPOL-03 at version 4
     */
    private static CompliancePolicy aStoredPolicy() {
        return CompliancePolicy.builder().id(UUID.randomUUID()).number(3).key("KPOL-03").title("Access policy")
                .ownerId(UUID.randomUUID()).body("Old text").version(4).build();
    }

    /**
     * Purpose:
     * Builds a user with a name, as the creator or last editor of a policy.
     *
     * Bigger picture:
     * The responses show the user's name, which lives on the user's profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param firstName the first name
     * @return the user with a random ID
     */
    private static User aNamedUser(String firstName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        return user;
    }

    /**
     * Purpose:
     * Pins the mapping of a create request.
     *
     * Bigger picture:
     * A new policy is in force from creation; the command service sets its key and number, never the body.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Turning a create request into a new policy")
    class ToEntity {

        /**
         * Purpose:
         * Checks that the client's fields are copied and every field the service owns stays empty.
         *
         * Bigger picture:
         * Number and key come from the organization's policy counter, never from a body.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Title, owner and text are copied, while number, key and controls are left to the service")
        void createRequest_copiesTheClientFieldsOnly() {
            // Arrange: an admin asks for a policy with one control.
            UUID ownerId = UUID.randomUUID();
            CompliancePolicyCreateRequest request = new CompliancePolicyCreateRequest("Access policy", ownerId,
                    "## Purpose", List.of(UUID.randomUUID()));

            // Act: the request becomes a new policy.
            CompliancePolicy policy = policyMapper.toEntity(request);

            // Assert: the client's fields are set, and nothing the service owns is.
            assertThat(policy.getTitle()).isEqualTo("Access policy");
            assertThat(policy.getOwnerId()).isEqualTo(ownerId);
            assertThat(policy.getBody()).isEqualTo("## Purpose");
            assertThat(policy.getKey()).isNull();
            assertThat(policy.getNumber()).isZero();
            assertThat(policy.getControls()).isEmpty();
        }
    }

    /**
     * Purpose:
     * Pins the mapping of a full update.
     *
     * Bigger picture:
     * An edit overwrites the text in place but must not change the key or number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Applying an edit to a stored policy")
    class UpdateEntity {

        /**
         * Purpose:
         * Checks that an edit replaces the client's fields and keeps key, number and version.
         *
         * Bigger picture:
         * Audit records cite the key, and only Hibernate bumps the version.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An edit overwrites the text and fields but keeps the key, number and stored version")
        void updateRequest_overwritesTheTextAndKeepsTheKey() {
            // Arrange: a policy at version 4 is edited against version 9.
            CompliancePolicy policy = aStoredPolicy();
            UUID newOwnerId = UUID.randomUUID();
            CompliancePolicyUpdateRequest request = new CompliancePolicyUpdateRequest("Access control policy",
                    newOwnerId, "New text", List.of(), 9);

            // Act: the edit is applied.
            policyMapper.updateEntity(policy, request);

            // Assert: the client's fields changed; the key, the number and the version did not.
            assertThat(policy.getTitle()).isEqualTo("Access control policy");
            assertThat(policy.getOwnerId()).isEqualTo(newOwnerId);
            assertThat(policy.getBody()).isEqualTo("New text");
            assertThat(policy.getKey()).isEqualTo("KPOL-03");
            assertThat(policy.getNumber()).isEqualTo(3);
            assertThat(policy.getVersion()).isEqualTo(4);
        }
    }

    /**
     * Purpose:
     * Pins a row of the policy register.
     *
     * Bigger picture:
     * The register shows every policy, its owner and who changed it last at a glance.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Building a row of the policy register")
    class ToListResponse {

        /**
         * Purpose:
         * Checks that a row shows the key, the owner with their positions and the last editor.
         *
         * Bigger picture:
         * An auditor scans the register for who owns and who changed a policy.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A row shows the key, the owner with their positions and the name of the member who last saved "
                + "the policy")
        void storedPolicy_showsItsKeyOwnerAndEditor() {
            // Arrange: Grace last saved the policy KPOL-03, owned by the CISO Ada.
            CompliancePolicy policy = aStoredPolicy();
            User grace = aNamedUser("Grace");
            policy.setUpdatedById(grace.getId());
            CompliancePolicyOwnerResponse owner = new CompliancePolicyOwnerResponse(policy.getOwnerId(), "Ada", null);

            // Act: the row is built.
            CompliancePolicyListResponse row = policyMapper.toListResponse(policy, grace, owner,
                    List.of(OrganizationMemberPosition.CISO));

            // Assert: the row shows the key, Ada as the CISO owner and Grace.
            assertThat(row.key()).isEqualTo("KPOL-03");
            assertThat(row.owner()).isEqualTo(owner);
            assertThat(row.ownerPositions()).containsExactly(OrganizationMemberPosition.CISO);
            assertThat(row.updatedById()).isEqualTo(grace.getId());
            assertThat(row.updatedByFirstName()).isEqualTo("Grace");
        }
    }

    /**
     * Purpose:
     * Pins the detail of a policy.
     *
     * Bigger picture:
     * The detail is what a reader reads and what an edit screen starts from.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Building the detail of a policy")
    class ToDetailResponse {

        /**
         * Purpose:
         * Checks that the detail shows the text, controls in the caller's order, users and version.
         *
         * Bigger picture:
         * The caller decides the order of the controls and their IDs, which the API promises.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The detail shows the text, the controls and IDs in the caller's order, both users, the owner "
                + "with their positions and the version")
        void policyWithControlsAndUsers_showsAllOfThemAndTheVersion() {
            // Arrange: Ada created the policy, Grace last saved it, Ada owns it without a position, and it backs one
            // passing control.
            CompliancePolicy policy = aStoredPolicy();
            User ada = aNamedUser("Ada");
            User grace = aNamedUser("Grace");
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).key("KCTL-82")
                    .name("Information security policies").outcome(ComplianceControlOutcome.PASS).build();

            // Act: the detail is built.
            CompliancePolicyOwnerResponse owner = new CompliancePolicyOwnerResponse(policy.getOwnerId(), "Ada", null);
            CompliancePolicyDetailResponse detail = policyMapper.toDetailResponse(policy, ada, grace, owner, List.of(),
                    List.of(control), List.of(control.getId()));

            // Assert: the text, the control, both users and version 4 are shown.
            assertThat(detail.body()).isEqualTo("Old text");
            assertThat(detail.controls()).hasSize(1);
            assertThat(detail.controls().getFirst().key()).isEqualTo("KCTL-82");
            assertThat(detail.controls().getFirst().name()).isEqualTo("Information security policies");
            assertThat(detail.controls().getFirst().outcome()).isEqualTo(ComplianceControlOutcome.PASS);
            assertThat(detail.controlIds()).containsExactly(control.getId());
            assertThat(detail.createdByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByFirstName()).isEqualTo("Grace");
            assertThat(detail.owner()).isEqualTo(owner);
            assertThat(detail.ownerPositions()).isEmpty();
            assertThat(detail.version()).isEqualTo(4);
        }
    }

    /**
     * Purpose:
     * Pins the owner of a policy as the register shows it.
     *
     * Bigger picture:
     * The id is stored on the policy and the names come from the identity domain, so a policy whose owner left
     * still names that owner by id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Nested
    @DisplayName("Describing the owner of a policy")
    class ToOwnerResponse {

        /**
         * Purpose:
         * Pins that a found owner is shown with the stored id and the user's names.
         *
         * Bigger picture:
         * Both sources, the policy and the identity domain, must reach the response.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The owner is shown with the id stored on the policy and the names of the user behind it")
        void foundOwner_isShownWithNames() {
            // Arrange: Ada Lovelace owns the policy.
            User ada = aNamedUser("Ada");
            ada.getProfile().setLastName("Lovelace");

            // Act: the owner is described.
            CompliancePolicyOwnerResponse owner = policyMapper.toOwnerResponse(ada.getId(), ada);

            // Assert: the id and both names are shown.
            assertThat(owner.id()).isEqualTo(ada.getId());
            assertThat(owner.firstName()).isEqualTo("Ada");
            assertThat(owner.lastName()).isEqualTo("Lovelace");
        }

        /**
         * Purpose:
         * Pins that an owner whose user is gone keeps the stored id without names.
         *
         * Bigger picture:
         * The id stays on the policy until an administrator names another owner, so the register still shows whom
         * to replace.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An owner whose user is gone keeps the stored id and shows no name")
        void missingOwnerUser_keepsTheIdWithoutNames() {
            // Arrange: the owner's user no longer exists.
            UUID ownerId = UUID.randomUUID();

            // Act: the owner is described without a user.
            CompliancePolicyOwnerResponse owner = policyMapper.toOwnerResponse(ownerId, null);

            // Assert: the id stays and the names are empty.
            assertThat(owner.id()).isEqualTo(ownerId);
            assertThat(owner.firstName()).isNull();
            assertThat(owner.lastName()).isNull();
        }
    }
}
