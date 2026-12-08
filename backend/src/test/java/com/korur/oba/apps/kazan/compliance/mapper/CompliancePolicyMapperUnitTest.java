package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins what {@link CompliancePolicyMapper} copies between policy requests, entities and
 * responses, and what it leaves to the command service.
 *
 * Bigger picture:
 * A client must never set a policy's key, review dates or version through a
 * body, and a list row must never carry the policy text.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Mapping compliance policies")
class CompliancePolicyMapperUnitTest {

    // The generated mapper needs no Spring context, so the test builds it directly.
    private final CompliancePolicyMapper policyMapper = new CompliancePolicyMapperImpl();

    /**
     * Purpose:
     * Builds a stored policy with its review dates.
     *
     * Bigger picture:
     * A stored policy carries the key, review dates and version an edit must keep.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the policy KPOL-03 at version 4
     */
    private static CompliancePolicy aStoredPolicy() {
        return CompliancePolicy.builder().id(UUID.randomUUID()).number(3).key("KPOL-03").title("Access policy")
                .ownerRole("CISO").body("Old text").reviewIntervalMonths(12)
                .lastReviewedOn(LocalDate.parse("2026-12-01")).nextReviewOn(LocalDate.parse("2027-12-01"))
                .version(4).build();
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
     * A new policy is in force from creation; the command service sets its review dates, never the body.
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
         * Key and review dates come from the counter and the day of creation, never from a body.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Title, owner, interval and text are copied, while key, review dates and controls are left to the service")
        void createRequest_copiesTheClientFieldsOnly() {
            // Arrange: an admin asks for a policy with one control.
            CompliancePolicyCreateRequest request = new CompliancePolicyCreateRequest("Access policy", "CISO", 6,
                    "## Purpose", List.of(UUID.randomUUID()));

            // Act: the request becomes a new policy.
            CompliancePolicy policy = policyMapper.toEntity(request);

            // Assert: the client's fields are set, and nothing the service owns is.
            assertThat(policy.getTitle()).isEqualTo("Access policy");
            assertThat(policy.getOwnerRole()).isEqualTo("CISO");
            assertThat(policy.getReviewIntervalMonths()).isEqualTo(6);
            assertThat(policy.getBody()).isEqualTo("## Purpose");
            assertThat(policy.getKey()).isNull();
            assertThat(policy.getLastReviewedOn()).isNull();
            assertThat(policy.getNextReviewOn()).isNull();
            assertThat(policy.getControls()).isEmpty();
        }
    }

    /**
     * Purpose:
     * Pins the mapping of a full update.
     *
     * Bigger picture:
     * An edit overwrites the text in place but must not move the policy through its lifecycle.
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
         * Checks that an edit replaces the client's fields and keeps key, review dates and version.
         *
         * Bigger picture:
         * Only creation and the review action set the dates, and only Hibernate bumps the version.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An edit overwrites the text and fields but keeps the key, review dates and stored version")
        void updateRequest_overwritesTheTextAndKeepsTheReviewDates() {
            // Arrange: a policy at version 4 is edited against version 9.
            CompliancePolicy policy = aStoredPolicy();
            CompliancePolicyUpdateRequest request = new CompliancePolicyUpdateRequest("Access control policy",
                    "CTO", 24, "New text", List.of(), 9);

            // Act: the edit is applied.
            policyMapper.updateEntity(policy, request);

            // Assert: the client's fields changed; the key, the review dates and the version did not.
            assertThat(policy.getTitle()).isEqualTo("Access control policy");
            assertThat(policy.getOwnerRole()).isEqualTo("CTO");
            assertThat(policy.getReviewIntervalMonths()).isEqualTo(24);
            assertThat(policy.getBody()).isEqualTo("New text");
            assertThat(policy.getKey()).isEqualTo("KPOL-03");
            assertThat(policy.getLastReviewedOn()).isEqualTo(LocalDate.parse("2026-12-01"));
            assertThat(policy.getNextReviewOn()).isEqualTo(LocalDate.parse("2027-12-01"));
            assertThat(policy.getVersion()).isEqualTo(4);
        }
    }

    /**
     * Purpose:
     * Pins a row of the policy register.
     *
     * Bigger picture:
     * The register shows the review state of every policy at a glance.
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
         * Checks that a row shows the review state and the last editor.
         *
         * Bigger picture:
         * A reviewer scans the register for the next review dates and who changed a policy.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A row shows the key, next review and the name of the member who last saved the policy")
        void storedPolicy_showsItsReviewStateAndEditor() {
            // Arrange: Grace last saved the policy KPOL-03.
            CompliancePolicy policy = aStoredPolicy();
            User grace = aNamedUser("Grace");
            policy.setUpdatedById(grace.getId());

            // Act: the row is built.
            CompliancePolicyListResponse row = policyMapper.toListResponse(policy, grace);

            // Assert: the row shows the review state and Grace.
            assertThat(row.key()).isEqualTo("KPOL-03");
            assertThat(row.nextReviewOn()).isEqualTo(LocalDate.parse("2027-12-01"));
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
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("The detail shows the text, the controls and IDs in the caller's order, both users and the version")
        void policyWithControlsAndUsers_showsAllOfThemAndTheVersion() {
            // Arrange: Ada created the policy, Grace last saved it, and it backs one passing control.
            CompliancePolicy policy = aStoredPolicy();
            User ada = aNamedUser("Ada");
            User grace = aNamedUser("Grace");
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).key("KCTL-82")
                    .name("Information security policies").outcome(ComplianceControlOutcome.PASS).build();

            // Act: the detail is built.
            CompliancePolicyDetailResponse detail = policyMapper.toDetailResponse(policy, ada, grace,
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
            assertThat(detail.version()).isEqualTo(4);
        }
    }
}
