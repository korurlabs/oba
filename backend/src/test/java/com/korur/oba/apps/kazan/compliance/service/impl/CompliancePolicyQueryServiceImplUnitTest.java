package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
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
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the policy reads: a list shows each policy with its last editor and its owner from
 * one user query and the owners' positions from one positions query, and a single read
 * shows the text, the controls in number order, the control IDs in the order the edit
 * screen sends back, the users, the owner with their positions and the version.
 *
 * Bigger picture:
 * The policy register is what an auditor reads first, so a row must name the right
 * editor and owner, and a foreign or deleted policy must read as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading compliance policies")
class CompliancePolicyQueryServiceImplUnitTest {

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

    // Answers the positions the owners hold, and the memberships the real validator reads for a write.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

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
     * @updated 2026-12-19
     */
    @BeforeEach
    void setUp() {
        service = new CompliancePolicyQueryServiceImpl(policyRepository,
                Mappers.getMapper(CompliancePolicyMapper.class),
                new CompliancePolicyValidator(policyRepository, controlRepository,
                        organizationMemberQueryService, loggingService),
                new ComplianceUserLookup(userQueryService), organizationMemberQueryService,
                new SortResolver(new LoggingService()), loggingService);
    }

    /**
     * Purpose:
     * Builds a policy of the organization with a key, a number, an owner and a text.
     *
     * Bigger picture:
     * Every test adds only the other fields its rule is about.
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
                .key(String.format("KPOL-%02d", number)).title("Policy " + number).ownerId(UUID.randomUUID())
                .body("## Purpose").build();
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
         * Pins that every row names its own last editor and owner with the owner's positions, in the order of
         * the query, from one user query and one positions query.
         *
         * Bigger picture:
         * An auditor asks who changed and who owns a policy, so a row must never show another policy's member, and
         * the register must not query once per row.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("Each policy is listed in the order read, with its last editor and its owner with positions, "
                + "from one user and one positions query")
        void twoPolicies_areListedInOrderWithTheirOwnEditorAndOwner() {
            // Arrange
            // KPOL-01 was last saved by Ada and is owned by Grace, the CISO; KPOL-02 was last saved by a member who
            // has since been deleted and is owned by Ada, who holds no position.
            User ada = aNamedUser("Ada", "Lovelace");
            User grace = aNamedUser("Grace", "Hopper");
            CompliancePolicy first = aPolicy(1);
            first.setUpdatedById(ada.getId());
            first.setOwnerId(grace.getId());
            CompliancePolicy second = aPolicy(2);
            second.setOwnerId(ada.getId());
            when(policyRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(first, second));
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId(), grace.getId())))
                    .thenReturn(List.of(ada, grace));
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId,
                    List.of(grace.getId(), ada.getId())))
                    .thenReturn(Map.of(grace.getId(), List.of(OrganizationMemberPosition.CISO)));

            // Act: a member opens the register.
            List<CompliancePolicyListResponse> policyList = service.listPolicies(organizationId,
                    new CompliancePolicyQueryRequest());

            // Assert
            // Both policies are listed in order with their own editor and owner; only Grace holds a position.
            assertThat(policyList)
                    .extracting(CompliancePolicyListResponse::key, CompliancePolicyListResponse::updatedByFirstName,
                            row -> row.owner().id(), row -> row.owner().firstName(),
                            CompliancePolicyListResponse::ownerPositions)
                    .containsExactly(
                            tuple("KPOL-01", "Ada", grace.getId(), "Grace", List.of(OrganizationMemberPosition.CISO)),
                            tuple("KPOL-02", null, ada.getId(), "Ada", List.of()));
            // The users and the positions were each read once for the whole list.
            verify(userQueryService, times(1)).getUserEntitiesByIds(any());
            verify(organizationMemberQueryService, times(1)).findPositionsByUserIds(any(), any());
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
        @DisplayName("An organization without policies gets an empty list, without a user or positions query")
        void noPolicies_answersAnEmptyListWithoutReadingUsers() {
            // Arrange: no policy matches.
            when(policyRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act: a member opens the register.
            List<CompliancePolicyListResponse> policyList = service.listPolicies(organizationId,
                    new CompliancePolicyQueryRequest());

            // Assert: the list is empty and no user or position was looked up.
            assertThat(policyList).isEmpty();
            verifyNoInteractions(userQueryService, organizationMemberQueryService);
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
         * Pins that the detail shows the text, owner with positions, users and version of the policy.
         *
         * Bigger picture:
         * The reader opens a policy to read what the organization commits to and who owns it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An existing policy answers with its text, owner with positions, creator, last editor and "
                + "version")
        void policyExists_answersItsTextOwnerUsersAndVersion() {
            // Arrange
            // KPOL-04 is at version 5, created and owned by Ada, the CISO, and last saved by Grace.
            User ada = aNamedUser("Ada", "Lovelace");
            User grace = aNamedUser("Grace", "Hopper");
            CompliancePolicy policy = aPolicy(4);
            policy.setCreatedById(ada.getId());
            policy.setUpdatedById(grace.getId());
            policy.setOwnerId(ada.getId());
            policy.setVersion(5);
            when(policyRepository.findByIdAndOrganizationId(policy.getId(), organizationId))
                    .thenReturn(Optional.of(policy));
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId(), grace.getId())))
                    .thenReturn(List.of(ada, grace));
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(ada.getId())))
                    .thenReturn(Map.of(ada.getId(), List.of(OrganizationMemberPosition.CISO)));

            // Act: the reader opens the policy.
            CompliancePolicyDetailResponse policyDetail = service.getPolicy(organizationId, policy.getId());

            // Assert: the detail shows the text, Ada as the CISO owner, both users and version 5.
            assertThat(policyDetail.key()).isEqualTo("KPOL-04");
            assertThat(policyDetail.body()).isEqualTo("## Purpose");
            assertThat(policyDetail.owner().id()).isEqualTo(ada.getId());
            assertThat(policyDetail.owner().firstName()).isEqualTo("Ada");
            assertThat(policyDetail.owner().lastName()).isEqualTo("Lovelace");
            assertThat(policyDetail.ownerPositions()).containsExactly(OrganizationMemberPosition.CISO);
            assertThat(policyDetail.createdByFirstName()).isEqualTo("Ada");
            assertThat(policyDetail.updatedByFirstName()).isEqualTo("Grace");
            assertThat(policyDetail.version()).isEqualTo(5);
        }

        /**
         * Purpose:
         * Pins that an owner who is gone keeps the stored id, with no names and no positions.
         *
         * Bigger picture:
         * The id stays on the policy until an administrator names another owner, so the reader still sees that the
         * policy needs one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A policy whose owner is gone shows the owner's id without names or positions")
        void ownerGone_showsTheIdWithoutNamesOrPositions() {
            // Arrange: the owner of KPOL-05 no longer exists and holds no membership.
            CompliancePolicy policy = aPolicy(5);
            when(policyRepository.findByIdAndOrganizationId(policy.getId(), organizationId))
                    .thenReturn(Optional.of(policy));

            // Act: the reader opens the policy.
            CompliancePolicyDetailResponse policyDetail = service.getPolicy(organizationId, policy.getId());

            // Assert: the owner's id stays, while the names and the positions are empty.
            assertThat(policyDetail.owner().id()).isEqualTo(policy.getOwnerId());
            assertThat(policyDetail.owner().firstName()).isNull();
            assertThat(policyDetail.owner().lastName()).isNull();
            assertThat(policyDetail.ownerPositions()).isEmpty();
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

    /**
     * Purpose:
     * Pins the mention search of policies.
     *
     * Bigger picture:
     * The picker types into this search, so it must stay inside the organization, take only the first page
     * and never put what is typed into a log line.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Searching the policies of an organization for a mention")
    class SearchEntities {

        @Test
        @DisplayName("The first page of the asked amount is read, sorted by number then ID, with the organization filter")
        void matchingSearch_readsFirstPageSortedByNumberThenId() {
            // Arrange: the repository answers two policies for the page.
            CompliancePolicy first = aPolicy(1);
            CompliancePolicy second = aPolicy(2);
            when(policyRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(first, second)));

            // Act: a mention searches for "pol" with room for five policies.
            List<CompliancePolicy> policies = service.searchEntities(organizationId, "pol", 5);

            // Assert: the policies come back in the order read.
            assertThat(policies).containsExactly(first, second);
            // The page is the first one, of the asked amount, sorted by number then ID.
            ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
            verify(policyRepository).findAll(any(Specification.class), pageCaptor.capture());
            Pageable page = pageCaptor.getValue();
            assertThat(page.getPageNumber()).isZero();
            assertThat(page.getPageSize()).isEqualTo(5);
            assertThat(page.getSort().toList()).extracting(Sort.Order::getProperty)
                    .containsExactly(CompliancePolicyConstant.FIELD_NUMBER, CompliancePolicyConstant.FIELD_ID);
        }

        @Test
        @DisplayName("An amount below one reads nothing")
        void amountZero_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: a mention searches with room for no policy.
            List<CompliancePolicy> policies = service.searchEntities(organizationId, "pol", 0);

            // Assert: nothing comes back and the repository was not used.
            assertThat(policies).isEmpty();
            verifyNoInteractions(policyRepository);
        }

        @Test
        @DisplayName("A search longer than the register's limit reads nothing")
        void searchLongerThanMaxLength_readsNothing() {
            // Arrange: a search one character over the limit.
            String longSearch = "a".repeat(CompliancePolicyConstant.SEARCH_MAX_LENGTH + 1);

            // Act: a mention searches with that text.
            List<CompliancePolicy> policies = service.searchEntities(organizationId, longSearch, 5);

            // Assert: nothing comes back and the repository was not used.
            assertThat(policies).isEmpty();
            verifyNoInteractions(policyRepository);
        }

        @Test
        @DisplayName("No log line carries the search text")
        void logLines_neverCarryTheSearchText() {
            // Arrange: the repository answers no policy.
            when(policyRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<CompliancePolicy>(List.of()));

            // Act: a mention searches for a distinctive text.
            service.searchEntities(organizationId, "zorbquill", 5);

            // Assert: every value given to the logger is collected, lowercased.
            List<String> loggedValues = new ArrayList<>();
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    loggedValues.add(String.valueOf(argument).toLowerCase());
                }
            }
            // Something was logged, and no value holds the text.
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorbquill");
            }
        }
    }

    /**
     * Purpose:
     * Pins the read of policies by ID for a mention.
     *
     * Bigger picture:
     * A mention resolves only to policies of the organization of the request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Reading policies by ID for a mention")
    class GetEntitiesByIds {

        @Test
        @DisplayName("The organization and the IDs are passed to the repository, and its answer is returned")
        void ids_passOrganizationAndIds() {
            // Arrange: two IDs and the policies the repository answers for them.
            CompliancePolicy first = aPolicy(1);
            CompliancePolicy second = aPolicy(2);
            List<UUID> ids = List.of(first.getId(), second.getId());
            when(policyRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    new LinkedHashSet<>(ids))).thenReturn(List.of(first, second));

            // Act: a mention reads the policies.
            List<CompliancePolicy> policies = service.getEntitiesByIds(organizationId, ids);

            // Assert: the policies come back in the order read.
            assertThat(policies).containsExactly(first, second);
        }

        @Test
        @DisplayName("No IDs read nothing")
        void emptyIds_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: a mention reads no policy.
            List<CompliancePolicy> policies = service.getEntitiesByIds(organizationId, List.of());

            // Assert: nothing comes back and the repository was not used.
            assertThat(policies).isEmpty();
            verifyNoInteractions(policyRepository);
        }
    }
}
