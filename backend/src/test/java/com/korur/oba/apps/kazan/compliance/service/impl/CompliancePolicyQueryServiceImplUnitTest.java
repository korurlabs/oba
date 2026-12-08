package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins the policy reads: a list shows each policy with its last editor from one user
 * query, and a single read shows the text, the controls in number order, the control IDs
 * in the order the edit screen sends back, the users and the version.
 *
 * Bigger picture:
 * The policy register is what an auditor reads first, so a row must name the right
 * editor, and a foreign or deleted policy must read as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading compliance policies")
class CompliancePolicyQueryServiceImplUnitTest {

    // A fixed moment, so the day of the review-due filter is known.
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    // The organization whose policies every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the policies of the organization.
    @Mock
    private CompliancePolicyRepository policyRepository;

    // Unused by the reads; the real validator needs it for the control check of a write.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Answers the creators and last editors of the policies.
    @Mock
    private UserQueryService userQueryService;

    // Receives the log lines of the reads and of a not-found refusal.
    @Mock
    private LoggingService loggingService;

    // The service under test, with the real mapper, validator, user lookup and sort resolver.
    private CompliancePolicyQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocked repositories and the real mapper, validator, user
     * lookup and sort resolver.
     *
     * Bigger picture:
     * Only the database is mocked, so the test pins what the client actually gets, and a
     * single read answers not found through the same validator check the writes use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new CompliancePolicyQueryServiceImpl(policyRepository,
                Mappers.getMapper(CompliancePolicyMapper.class),
                new CompliancePolicyValidator(policyRepository, controlRepository, loggingService),
                new ComplianceUserLookup(userQueryService), new SortResolver(new LoggingService()),
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    /**
     * Purpose:
     * Builds a policy of the organization with a key, a number and its review dates.
     *
     * Bigger picture:
     * Every policy that exists is in force, so it always carries both review dates; each
     * test adds only the other fields its rule is about.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param number the policy number
     * @return the policy with a random ID
     */
    private CompliancePolicy aPolicy(int number) {
        return CompliancePolicy.builder().id(UUID.randomUUID()).organizationId(organizationId).number(number)
                .key(String.format("KPOL-%02d", number)).title("Policy " + number).ownerRole("CISO")
                .body("## Purpose").reviewIntervalMonths(12).lastReviewedOn(LocalDate.parse("2026-11-01"))
                .nextReviewOn(LocalDate.parse("2027-11-01")).build();
    }

    /**
     * Purpose:
     * Builds a control of the organization with a number and a name.
     *
     * Bigger picture:
     * A policy shows its controls by number, so each test control has its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id the control ID
     * @param number the control number
     * @return the control
     */
    private ComplianceControl aControl(UUID id, int number) {
        return ComplianceControl.builder().id(id).organizationId(organizationId).number(number)
                .key("KCTL-" + number).name("Control " + number).outcome(ComplianceControlOutcome.PASS).build();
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
     * @param lastName the last name
     * @return the user with a random ID
     */
    private static User aNamedUser(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    /**
     * Purpose:
     * Pins the rows of the policy register.
     *
     * Bigger picture:
     * The register is read on every visit, so it must query the users once, whatever its length.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Listing the policies of an organization")
    class ListPolicies {

        /**
         * Purpose:
         * Pins that every row names its own last editor, in the order of the query.
         *
         * Bigger picture:
         * An auditor asks who changed a policy last, so a row must never show another policy's editor.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Each policy is listed in the order read, with the name of the member who last saved it")
        void twoPolicies_areListedInOrderWithTheirOwnEditor() {
            // Arrange
            // KPOL-01 was last saved by Ada; KPOL-02 by a member who has since been deleted.
            User ada = aNamedUser("Ada", "Lovelace");
            CompliancePolicy first = aPolicy(1);
            first.setUpdatedById(ada.getId());
            CompliancePolicy second = aPolicy(2);
            when(policyRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(first, second));
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId()))).thenReturn(List.of(ada));

            // Act: a member opens the register.
            List<CompliancePolicyListResponse> policyList = service.listPolicies(organizationId,
                    new CompliancePolicyQueryRequest());

            // Assert: both policies are listed in order; only the first names an editor.
            assertThat(policyList)
                    .extracting(CompliancePolicyListResponse::key, CompliancePolicyListResponse::updatedByFirstName)
                    .containsExactly(tuple("KPOL-01", "Ada"), tuple("KPOL-02", null));
        }

        /**
         * Purpose:
         * Pins that an empty register reads no users.
         *
         * Bigger picture:
         * A new organization opens an empty register often, which must not cost a user query.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An organization without policies gets an empty list, without a user query")
        void noPolicies_answersAnEmptyListWithoutReadingUsers() {
            // Arrange: no policy matches.
            when(policyRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act: a member opens the register.
            List<CompliancePolicyListResponse> policyList = service.listPolicies(organizationId,
                    new CompliancePolicyQueryRequest());

            // Assert: the list is empty and no user was looked up.
            assertThat(policyList).isEmpty();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * Pins the single read of a policy.
     *
     * Bigger picture:
     * The detail feeds both the reader and the edit screen, which sends the version and the control IDs back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Reading one policy")
    class GetPolicy {

        /**
         * Purpose:
         * Pins that the detail shows the text, review dates, users and version of the policy.
         *
         * Bigger picture:
         * The reader opens a policy to read what the organization commits to and when it is next reviewed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An existing policy answers with its text, review dates, creator, last editor and version")
        void policyExists_answersItsTextDatesUsersAndVersion() {
            // Arrange
            // KPOL-04 is at version 5, created by Ada and last saved by Grace.
            User ada = aNamedUser("Ada", "Lovelace");
            User grace = aNamedUser("Grace", "Hopper");
            CompliancePolicy policy = aPolicy(4);
            policy.setLastReviewedOn(LocalDate.parse("2026-12-01"));
            policy.setNextReviewOn(LocalDate.parse("2027-12-01"));
            policy.setCreatedById(ada.getId());
            policy.setUpdatedById(grace.getId());
            policy.setVersion(5);
            when(policyRepository.findByIdAndOrganizationId(policy.getId(), organizationId))
                    .thenReturn(Optional.of(policy));
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId(), grace.getId())))
                    .thenReturn(List.of(ada, grace));

            // Act: the reader opens the policy.
            CompliancePolicyDetailResponse policyDetail = service.getPolicy(organizationId, policy.getId());

            // Assert: the detail shows the text, both dates, both users and version 5.
            assertThat(policyDetail.key()).isEqualTo("KPOL-04");
            assertThat(policyDetail.body()).isEqualTo("## Purpose");
            assertThat(policyDetail.nextReviewOn()).isEqualTo(LocalDate.parse("2027-12-01"));
            assertThat(policyDetail.createdByFirstName()).isEqualTo("Ada");
            assertThat(policyDetail.updatedByFirstName()).isEqualTo("Grace");
            assertThat(policyDetail.version()).isEqualTo(5);
        }

        /**
         * Purpose:
         * Pins the two orders of the controls: by number for reading, by ID text for the edit screen.
         *
         * Bigger picture:
         * The reader expects KCTL-9 before KCTL-10, and the edit screen must send an unchanged set back as an
         * unchanged list, in the order the database sorts UUIDs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("The controls are shown by number, and their IDs are listed in the order the database sorts them")
        void policyWithControls_showsThemByNumberAndTheirIdsSortedByText() {
            // Arrange
            // The policy backs KCTL-10, whose ID sorts first as text, and KCTL-9, whose ID sorts last.
            UUID firstAsText = UUID.fromString("10000000-0000-4000-8000-000000000000");
            UUID lastAsText = UUID.fromString("f0000000-0000-4000-8000-000000000000");
            CompliancePolicy policy = aPolicy(1);
            policy.getControls().add(aControl(firstAsText, 10));
            policy.getControls().add(aControl(lastAsText, 9));
            when(policyRepository.findByIdAndOrganizationId(policy.getId(), organizationId))
                    .thenReturn(Optional.of(policy));

            // Act: the reader opens the policy.
            CompliancePolicyDetailResponse policyDetail = service.getPolicy(organizationId, policy.getId());

            // Assert: KCTL-9 comes before KCTL-10, while the IDs follow their text order.
            assertThat(policyDetail.controls()).extracting(ComplianceRequirementControlResponse::key)
                    .containsExactly("KCTL-9", "KCTL-10");
            assertThat(policyDetail.controlIds()).containsExactly(firstAsText, lastAsText);
        }

        /**
         * Purpose:
         * Pins that a policy the organization does not have answers not found and reads no users.
         *
         * Bigger picture:
         * A policy of another organization, a deleted one and a missing one answer the same, so a caller cannot
         * probe IDs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A policy the organization does not have reads as not found, without reading users")
        void policyNotFound_throwsNotFoundAndReadsNoUsers() {
            // Arrange: the organization has no live policy with this ID.
            UUID policyId = UUID.randomUUID();
            when(policyRepository.findByIdAndOrganizationId(policyId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: opening the policy fails as not found, and no user was looked up.
            assertThatThrownBy(() -> service.getPolicy(organizationId, policyId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(userQueryService);
        }
    }
}
