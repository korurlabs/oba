package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins how {@link ComplianceRequirementQueryServiceImpl} derives requirement statuses
 * and builds requirement rows from the organization's applicability rows and control links.
 *
 * Bigger picture:
 * Requirement status is never stored: every read derives it from the organization's
 * own decisions and control outcomes. These tests keep the statuses in request order,
 * pass the right row and links to the mapper, and skip the organization queries when
 * nothing matches.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRequirementQueryServiceImplUnitTest {

    // The organization whose decisions and links are read.
    private final UUID organizationId = UUID.randomUUID();

    // The framework most test requirements belong to, so their rows show its key.
    private static final ComplianceFramework ISO = ComplianceFramework.builder().id(UUID.randomUUID())
            .key("ISO27001:2022").build();

    // Supplies the requirements a list matches.
    @Mock
    private ComplianceRequirementRepository requirementRepository;

    // Supplies the organization's applicability rows.
    @Mock
    private ComplianceApplicabilityRepository applicabilityRepository;

    // Supplies the organization's control links with their outcomes.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Supplies the frameworks of the listed requirements, ordered by key.
    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    // Supplies the members who decided last.
    @Mock
    private UserQueryService userQueryService;

    // Verified to receive the row, the derived status and the links.
    @Mock
    private ComplianceFrameworkMapper frameworkMapper;

    // Turns the list query into a sort.
    @Mock
    private SortResolver sortResolver;

    // Receives the service's log lines; nothing is asserted on it.
    @Mock
    private LoggingService loggingService;

    // Built by hand so the real readiness calculator can be passed in.
    private ComplianceRequirementQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocks and the real readiness calculator.
     *
     * Bigger picture:
     * Only the status rules run for real; every data source is a mock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        // The real calculator, so the statuses checked here are the production rules.
        service = new ComplianceRequirementQueryServiceImpl(requirementRepository, applicabilityRepository,
                controlRepository, frameworkRepository, new ComplianceUserLookup(userQueryService),
                new ComplianceLinkGrouper(), frameworkMapper,
                new ComplianceReadinessCalculator(), sortResolver, loggingService);
    }

    /**
     * Purpose:
     * Groups the cases of deriving requirement statuses.
     *
     * Bigger picture:
     * Callers pair each status with its requirement by position, so the order is part of the contract.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Deriving the statuses of requirements")
    class DeriveStatuses {

        /**
         * Purpose:
         * Checks that statuses combine each requirement's applicability and linked outcomes
         * and come back in the order of the requirements given.
         *
         * Bigger picture:
         * Callers pair each status with its requirement by position, so the order is part of the contract.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("Each requirement gets the status its decision and linked control outcomes give, in the order the requirements were asked for")
        void requirementsWithDecisionsAndOutcomes_getTheirStatusesInRequestOrder() {
            // Arrange
            // Four requirements: one nobody touched, one excluded, one with a passing control, one with a passing and a partial control.
            ComplianceRequirement undecided = aRequirement();
            ComplianceRequirement excluded = aRequirement();
            ComplianceRequirement passed = aRequirement();
            ComplianceRequirement mixed = aRequirement();
            List<ComplianceRequirement> requirements = List.of(undecided, excluded, passed, mixed);
            // The organization excluded only the second requirement.
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(anApplicabilityRow(excluded, false, null)));
            // Each link is a stubbed mock itself, so the links are built before the stubbing below.
            List<ComplianceRequirementControlLinkProjection> links = List.of(
                    aControlLinkWithOutcome(passed, ComplianceControlOutcome.PASS),
                    aControlLinkWithOutcome(mixed, ComplianceControlOutcome.PASS),
                    aControlLinkWithOutcome(mixed, ComplianceControlOutcome.PARTIAL));
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(links);

            // Act
            List<ComplianceRequirementStatus> statuses = service.deriveStatuses(organizationId, requirements);

            // Assert: untouched is not implemented, excluded is not applicable, a pass is implemented, a pass with a partial is partly implemented.
            assertThat(statuses).containsExactly(
                    ComplianceRequirementStatus.NOT_IMPLEMENTED,
                    ComplianceRequirementStatus.NOT_APPLICABLE,
                    ComplianceRequirementStatus.IMPLEMENTED,
                    ComplianceRequirementStatus.PARTIALLY_IMPLEMENTED);
        }
    }

    /**
     * Purpose:
     * Groups the cases of building the detail row of one requirement.
     *
     * Bigger picture:
     * The row returned after an applicability change must match the row the list shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Showing the detail of a requirement")
    class ToDetail {

        /**
         * Purpose:
         * Checks that a single row passes the framework key, the requirement's applicability row, its decider, the
         * derived status and the links to the mapper.
         *
         * Bigger picture:
         * The row returned after an applicability change must match the row the list shows; the requirement and the
         * row hold only IDs, so the framework and the decider are read by ID.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("The detail is built from the same row the list shows: framework key, decision, decider, status and control links")
        void requirementWithRowAndLinks_isPassedToTheMapperAndAnswersItsDetail() {
            // Arrange
            // An excluded requirement, decided by a member, with one failing control.
            ComplianceRequirement requirement = aRequirement();
            User decider = User.builder().id(UUID.randomUUID()).build();
            ComplianceApplicability row = anApplicabilityRow(requirement, false, decider);
            ComplianceRequirementControlLinkProjection link = aControlLinkWithOutcome(requirement, ComplianceControlOutcome.FAIL);
            ComplianceRequirementListResponse listRow = mock(ComplianceRequirementListResponse.class);
            ComplianceRequirementDetailResponse detailOfTheRow = mock(ComplianceRequirementDetailResponse.class);
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection())).thenReturn(List.of(row));
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of(link));
            // The framework and the decider are read by ID.
            when(frameworkRepository.findByIdInOrderByKeyAsc(anyCollection())).thenReturn(List.of(ISO));
            when(userQueryService.getUserEntitiesByIds(List.of(decider.getId()))).thenReturn(List.of(decider));
            // The mapper builds the list row from exactly these facts, and the detail from that list row.
            when(frameworkMapper.toRequirementListResponse(requirement, "ISO27001:2022", row, decider, false,
                    ComplianceRequirementStatus.NOT_APPLICABLE, List.of(link))).thenReturn(listRow);
            when(frameworkMapper.toRequirementDetailResponse(listRow)).thenReturn(detailOfTheRow);

            // Act: the member opens the requirement.
            ComplianceRequirementDetailResponse detail = service.toDetail(organizationId, requirement);

            // Assert: the detail is the one the mapper built from the list row.
            assertThat(detail).isSameAs(detailOfTheRow);
        }

        /**
         * Purpose:
         * Checks that a requirement without an applicability row and without links is passed to the mapper as
         * applicable and not implemented.
         *
         * Bigger picture:
         * An untouched requirement applies and has no control yet, which is open work.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A requirement nobody decided on and no control serves is applicable and not implemented, with no decider read")
        void requirementWithoutRowAndLinks_isApplicableAndNotImplemented() {
            // Arrange
            // A requirement the organization has neither decided on nor linked to a control.
            ComplianceRequirement requirement = aRequirement();
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection())).thenReturn(List.of());
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of());

            // Act: the member opens the requirement.
            service.toDetail(organizationId, requirement);

            // Assert: the mapper is told it is applicable, not implemented and has no links, and no decider was looked up.
            verify(frameworkMapper).toRequirementListResponse(requirement, null, null, null, true,
                    ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());
            verify(userQueryService, never()).getUserEntitiesByIds(any());
        }

        /**
         * Purpose:
         * Checks that the row of a requirement without an applicability row, built by the real mapper, is applicable
         * with no justification and no decider.
         *
         * Bigger picture:
         * Every requirement applies until the organization excludes it, so the Statement of Applicability shows an
         * undecided requirement as applicable.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A requirement nobody decided on is shown as applicable, with no justification and no decider")
        void requirementWithoutApplicabilityRow_answersApplicableWithoutDecider() {
            // Arrange
            // A requirement the organization has not decided on, read through the real mapper.
            ComplianceRequirement requirement = aRequirement();
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection())).thenReturn(List.of());
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of());
            when(frameworkRepository.findByIdInOrderByKeyAsc(anyCollection())).thenReturn(List.of(ISO));

            // Act: the member opens the requirement.
            ComplianceRequirementDetailResponse detail = aServiceWithTheRealMapper().toDetail(organizationId, requirement);

            // Assert: it is applicable and not implemented, and carries no justification and no decider.
            assertThat(detail.applicable()).isTrue();
            assertThat(detail.justification()).isNull();
            assertThat(detail.applicabilityUpdatedById()).isNull();
            assertThat(detail.applicabilityUpdatedByFirstName()).isNull();
            assertThat(detail.status()).isEqualTo(ComplianceRequirementStatus.NOT_IMPLEMENTED);
        }

        /**
         * Purpose:
         * Checks that a row's own decision, applicable or not, reaches the answer together with its justification and
         * the decider's name.
         *
         * Bigger picture:
         * An auditor reads who excluded or included a requirement and why, so a recorded decision always wins over the
         * default.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A recorded decision wins over the default and shows its justification and the name of the member who decided")
        void requirementWithApplicabilityRow_answersTheRowsDecisionAndTheDecidersName() {
            // Arrange
            // Two requirements, one excluded and one included, both decided by Ada Lovelace.
            ComplianceRequirement excluded = aRequirement();
            ComplianceRequirement included = aRequirement();
            User decider = User.builder().id(UUID.randomUUID())
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection())).thenReturn(
                    List.of(anApplicabilityRow(excluded, false, decider)), List.of(anApplicabilityRow(included, true, decider)));
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of());
            when(frameworkRepository.findByIdInOrderByKeyAsc(anyCollection())).thenReturn(List.of(ISO));
            when(userQueryService.getUserEntitiesByIds(List.of(decider.getId()))).thenReturn(List.of(decider));
            ComplianceRequirementQueryServiceImpl serviceWithTheRealMapper = aServiceWithTheRealMapper();

            // Act: the member opens each requirement.
            ComplianceRequirementDetailResponse excludedDetail = serviceWithTheRealMapper.toDetail(organizationId, excluded);
            ComplianceRequirementDetailResponse includedDetail = serviceWithTheRealMapper.toDetail(organizationId, included);

            // Assert: the excluded one is not applicable with its justification and Ada's name; the included one is applicable.
            assertThat(excludedDetail.applicable()).isFalse();
            assertThat(excludedDetail.status()).isEqualTo(ComplianceRequirementStatus.NOT_APPLICABLE);
            assertThat(excludedDetail.justification()).isEqualTo("No premises");
            assertThat(excludedDetail.applicabilityUpdatedById()).isEqualTo(decider.getId());
            assertThat(excludedDetail.applicabilityUpdatedByFirstName()).isEqualTo("Ada");
            assertThat(excludedDetail.applicabilityUpdatedByLastName()).isEqualTo("Lovelace");
            assertThat(includedDetail.applicable()).isTrue();
            assertThat(includedDetail.status()).isEqualTo(ComplianceRequirementStatus.NOT_IMPLEMENTED);
        }

        /**
         * Purpose:
         * Checks that a row whose decider was deleted keeps its decision and answers no decider name.
         *
         * Bigger picture:
         * Deleting a member clears the row's editor ID; the decision must still show, without a name to read.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A decision whose member was deleted still shows, without a name")
        void deletedDecider_keepsTheDecisionWithoutNames() {
            // Arrange
            // A requirement excluded by a member who has since been deleted, so the row has no editor.
            ComplianceRequirement requirement = aRequirement();
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(anApplicabilityRow(requirement, false, null)));
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of());
            when(frameworkRepository.findByIdInOrderByKeyAsc(anyCollection())).thenReturn(List.of(ISO));

            // Act: the member opens the requirement.
            ComplianceRequirementDetailResponse detail = aServiceWithTheRealMapper().toDetail(organizationId, requirement);

            // Assert: the exclusion and its justification show, there is no decider, and no user was looked up.
            assertThat(detail.applicable()).isFalse();
            assertThat(detail.justification()).isEqualTo("No premises");
            assertThat(detail.applicabilityUpdatedById()).isNull();
            assertThat(detail.applicabilityUpdatedByFirstName()).isNull();
            assertThat(detail.applicabilityUpdatedByLastName()).isNull();
            verify(userQueryService, never()).getUserEntitiesByIds(any());
        }

        /**
         * Purpose:
         * Checks that a decider without a profile answers the decider's ID and no names.
         *
         * Bigger picture:
         * Some members have no profile yet; their decisions must still show who made them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A decision by a member without a profile shows who decided, without a name")
        void deciderWithoutProfile_answersTheIdWithoutNames() {
            // Arrange
            // A requirement included by a member who has no profile yet.
            ComplianceRequirement requirement = aRequirement();
            User decider = User.builder().id(UUID.randomUUID()).profile(null).build();
            when(applicabilityRepository.findRows(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(anApplicabilityRow(requirement, true, decider)));
            when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of());
            when(frameworkRepository.findByIdInOrderByKeyAsc(anyCollection())).thenReturn(List.of(ISO));
            when(userQueryService.getUserEntitiesByIds(List.of(decider.getId()))).thenReturn(List.of(decider));

            // Act: the member opens the requirement.
            ComplianceRequirementDetailResponse detail = aServiceWithTheRealMapper().toDetail(organizationId, requirement);

            // Assert: the decider's ID shows and both names are empty.
            assertThat(detail.applicable()).isTrue();
            assertThat(detail.applicabilityUpdatedById()).isEqualTo(decider.getId());
            assertThat(detail.applicabilityUpdatedByFirstName()).isNull();
            assertThat(detail.applicabilityUpdatedByLastName()).isNull();
        }
    }

    /**
     * Purpose:
     * Groups the cases of listing requirements.
     *
     * Bigger picture:
     * The Statement of Applicability reads the list in framework key order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Listing the requirements")
    class ListRequirements {

        /**
         * Purpose:
         * Checks that the rows the database grouped by framework ID come back in framework key order, keeping the
         * database order within each framework.
         *
         * Bigger picture:
         * A requirement holds only its framework ID, so the database cannot sort by framework key; the Statement of
         * Applicability must still read one framework after the other in key order, each in natural code order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("Without a chosen sort, requirements are grouped by framework key and keep the database order within each framework")
        void defaultSort_groupsByFrameworkKeyAndKeepsTheDatabaseOrderWithin() {
            // Arrange
            // Two frameworks: ISO27001:2022 with two requirements and NIS2 with one.
            ComplianceFramework nis2 = ComplianceFramework.builder().id(UUID.randomUUID()).key("NIS2").build();
            ComplianceRequirement isoFirst = aRequirement();
            ComplianceRequirement isoSecond = aRequirement();
            ComplianceRequirement nisFirst = ComplianceRequirement.builder().id(UUID.randomUUID())
                    .frameworkId(nis2.getId()).build();
            ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
            Sort sort = Sort.by("frameworkId", "code", "id");
            when(sortResolver.toSort(query)).thenReturn(sort);
            // The database groups by framework ID, whose order is random; here the NIS2 group comes before the ISO one.
            when(requirementRepository.findAll(any(Specification.class), eq(sort)))
                    .thenReturn(List.of(nisFirst, isoFirst, isoSecond));
            when(frameworkRepository.findByIdInOrderByKeyAsc(anyCollection())).thenReturn(List.of(ISO, nis2));
            when(frameworkMapper.toRequirementListResponse(any(), any(), any(), any(), anyBoolean(), any(), any()))
                    .thenReturn(mock(ComplianceRequirementListResponse.class));

            // Act: the member opens the requirement list.
            service.listRequirements(organizationId, query);

            // Assert: the ISO requirements are built first, in database order, then the NIS2 one.
            InOrder inOrder = inOrder(frameworkMapper);
            inOrder.verify(frameworkMapper).toRequirementListResponse(eq(isoFirst), eq("ISO27001:2022"), any(), any(),
                    anyBoolean(), any(), any());
            inOrder.verify(frameworkMapper).toRequirementListResponse(eq(isoSecond), eq("ISO27001:2022"), any(), any(),
                    anyBoolean(), any(), any());
            inOrder.verify(frameworkMapper).toRequirementListResponse(eq(nisFirst), eq("NIS2"), any(), any(), anyBoolean(),
                    any(), any());
        }

        /**
         * Purpose:
         * Checks that a list with no matching requirement returns empty without the applicability and link queries.
         *
         * Bigger picture:
         * A filter that matches nothing must not cost the organization queries.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("A filter that matches no requirement gives an empty list and reads no decisions or control links")
        void noMatch_skipsTheOrganizationQueries() {
            // Arrange
            // A filter that matches no requirement.
            ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
            when(sortResolver.toSort(query)).thenReturn(Sort.unsorted());
            when(requirementRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act: the member opens the requirement list.
            List<ComplianceRequirementListResponse> requirementList = service.listRequirements(organizationId, query);

            // Assert: the list is empty and neither decisions nor control links were read.
            assertThat(requirementList).isEmpty();
            verify(applicabilityRepository, never()).findRows(any(), anyCollection());
            verify(controlRepository, never()).findRequirementLinks(any(), anyCollection());
        }
    }

    /**
     * Purpose:
     * Builds the service with the generated {@link ComplianceFrameworkMapperImpl} instead of the mock.
     *
     * Bigger picture:
     * The applicable flag comes from the service and the null-safe decision and name fields from the mapper, so
     * these cases check the answer the client gets from both together.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the service over the mocked data sources and the real mapper
     */
    private ComplianceRequirementQueryServiceImpl aServiceWithTheRealMapper() {
        return new ComplianceRequirementQueryServiceImpl(requirementRepository, applicabilityRepository,
                controlRepository, frameworkRepository, new ComplianceUserLookup(userQueryService),
                new ComplianceLinkGrouper(), new ComplianceFrameworkMapperImpl(),
                new ComplianceReadinessCalculator(), sortResolver, loggingService);
    }

    /**
     * Purpose:
     * Builds a requirement of the ISO framework with a random id.
     *
     * Bigger picture:
     * Statuses and rows are keyed by requirement id; the framework ID lets a row find its framework key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return a requirement with only an id and a framework ID
     */
    private static ComplianceRequirement aRequirement() {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(ISO.getId()).build();
    }

    /**
     * Purpose:
     * Builds the organization's applicability row of a requirement.
     *
     * Bigger picture:
     * Gives the tests a decision with a justification and an optional decider.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirement the requirement the decision is about
     * @param applicable whether the requirement applies
     * @param updatedBy the user who decided, or null
     * @return the applicability row
     */
    private ComplianceApplicability anApplicabilityRow(ComplianceRequirement requirement, boolean applicable,
                                                       User updatedBy) {
        UUID updatedById = null;
        // A decider given by the test is recorded by ID, as the row stores it; null leaves the row without one.
        if (updatedBy != null) {
            updatedById = updatedBy.getId();
        }
        return ComplianceApplicability.builder().organizationId(organizationId).requirementId(requirement.getId())
                .applicable(applicable).justification("No premises").updatedById(updatedById).build();
    }

    /**
     * Purpose:
     * Builds a mocked link from a requirement to a control with the given outcome.
     *
     * Bigger picture:
     * The status rules read only the requirement id and the outcome of each link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirement the requirement the control serves
     * @param outcome the outcome of the linked control
     * @return the stubbed link projection
     */
    private static ComplianceRequirementControlLinkProjection aControlLinkWithOutcome(ComplianceRequirement requirement,
                                                                                      ComplianceControlOutcome outcome) {
        ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
        when(link.getRequirementId()).thenReturn(requirement.getId());
        when(link.getOutcome()).thenReturn(outcome);
        return link;
    }
}
