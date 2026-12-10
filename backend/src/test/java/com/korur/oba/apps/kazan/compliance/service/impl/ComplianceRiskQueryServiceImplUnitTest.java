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
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskReviewOverdueRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskReviewRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Pins the risk reads: a list reads each link type in one query for all its risks and gives every risk its own links,
 * its level and the requirements derived from its controls, and the vulnerability domain reads risk IDs and summaries
 * from here.
 *
 * Bigger picture:
 * The risk register is read on every visit, so it must not query once per risk, and the requirements of a risk follow
 * from the controls chosen to treat it, never from a separate link.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading compliance risks")
class ComplianceRiskQueryServiceImplUnitTest {

    // The business day of the fixed clock: 22:30 UTC on 2026-12-06 is already 01:30 on 2026-12-07 in Istanbul.
    private static final LocalDate BUSINESS_TODAY = LocalDate.of(2026, 12, 7);

    // The organization whose risks every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the risks, their asset, control and vulnerability links and the requirements of their controls.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // The service under test, with the real mappers, calculators, grouper and sort resolver.
    private ComplianceRiskQueryServiceImpl service;

    // Answers the last editors of the listed risks.
    @Mock
    private UserQueryService userQueryService;

    // Receives the not-found line of a risk read.
    @Mock
    private LoggingService loggingService;

    // Answers the review history of a risk; empty unless a test says otherwise.
    @Mock
    private ComplianceRiskReviewRepository reviewRepository;

    // Answers the positions of the risk owners; an empty map unless a test says otherwise.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    /**
     * Purpose:
     * Builds the service with mocked repositories and the real mappers, calculators, link grouper, sort resolver,
     * overdue rule and risk validator, on a business calendar fixed between the UTC and the Istanbul midnight.
     *
     * Bigger picture:
     * Only the database is mocked, so the test pins the grouping and the derived levels the client actually gets, and
     * a single read answers not found through the same validator check the writes use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-06T22:30:00Z"), ZoneOffset.UTC);
        BusinessCalendar businessCalendar = new BusinessCalendar(clock);
        service = new ComplianceRiskQueryServiceImpl(riskRepository,
                Mappers.getMapper(ComplianceRiskMapper.class), Mappers.getMapper(ComplianceAssetMapper.class),
                new ComplianceRiskLevelCalculator(loggingService), new ComplianceAssetCriticalityCalculator(),
                new ComplianceLinkGrouper(), new ComplianceUserLookup(userQueryService),
                new SortResolver(new LoggingService()),
                new ComplianceRiskValidator(riskRepository, businessCalendar, organizationMemberQueryService,
                        loggingService),
                loggingService, reviewRepository, businessCalendar, new ComplianceRiskReviewOverdueRule(),
                organizationMemberQueryService);
    }

    /**
     * Purpose:
     * Builds one row of the risk to vulnerability join, for an open KVE-01 with impact score 9.1.
     *
     * Bigger picture:
     * Both the risk list and the vulnerability domain read this projection, so one helper serves both sides.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param riskId ID of the risk
     * @param riskKey key of the risk
     * @param vulnerabilityId ID of the vulnerability
     * @param score risk score, likelihood times impact
     * @return the link row
     */
    private static ComplianceRiskVulnerabilityLinkProjection aVulnerabilityLink(UUID riskId, String riskKey,
                                                                                UUID vulnerabilityId, int score) {
        ComplianceRiskVulnerabilityLinkProjection link = mock(ComplianceRiskVulnerabilityLinkProjection.class);
        lenient().when(link.getRiskId()).thenReturn(riskId);
        lenient().when(link.getRiskKey()).thenReturn(riskKey);
        lenient().when(link.getRiskScore()).thenReturn(score);
        lenient().when(link.getVulnerabilityId()).thenReturn(vulnerabilityId);
        lenient().when(link.getVulnerabilityKey()).thenReturn("KVE-01");
        lenient().when(link.getImpactScore()).thenReturn(new BigDecimal("9.1"));
        lenient().when(link.getStatus()).thenReturn(VulnerabilityStatus.OPEN);
        return link;
    }

    /**
     * Purpose:
     * Builds one row of the risk to asset join, without the asset's protection levels.
     *
     * Bigger picture:
     * The detail reads its asset IDs from these rows, so a test sets the asset links the database would answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param riskId ID of the risk
     * @param assetId ID of the asset
     * @return the link row
     */
    private static ComplianceRiskAssetLinkProjection anAssetLink(UUID riskId, UUID assetId) {
        ComplianceRiskAssetLinkProjection link = mock(ComplianceRiskAssetLinkProjection.class);
        lenient().when(link.getRiskId()).thenReturn(riskId);
        lenient().when(link.getAssetId()).thenReturn(assetId);
        return link;
    }

    /**
     * Purpose:
     * Builds one requirement met by a control of the risk.
     *
     * Bigger picture:
     * The requirements of a risk are derived from these rows, so the tests that check the derivation build them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-09
     * @param riskId ID of the risk
     * @param requirementId ID of the requirement
     * @return the link row
     */
    private static ComplianceRiskRequirementLinkProjection aRequirementLink(UUID riskId, UUID requirementId) {
        ComplianceRiskRequirementLinkProjection link = mock(ComplianceRiskRequirementLinkProjection.class);
        lenient().when(link.getRiskId()).thenReturn(riskId);
        lenient().when(link.getRequirementId()).thenReturn(requirementId);
        return link;
    }

    /**
     * Purpose:
     * Builds one row of the risk to control join, for a control with outcome PASS.
     *
     * Bigger picture:
     * The controls of a risk are read from these rows, and the detail takes its control IDs from them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-09
     * @param riskId ID of the risk
     * @param controlId ID of the control
     * @param controlKey key of the control
     * @return the link row
     */
    private static ComplianceControlLinkProjection aControlLink(UUID riskId, UUID controlId, String controlKey) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        lenient().when(link.getOwnerId()).thenReturn(riskId);
        lenient().when(link.getControlId()).thenReturn(controlId);
        lenient().when(link.getControlKey()).thenReturn(controlKey);
        lenient().when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskQueryServiceImpl#listRisks} fills the rows of the risk register.
     *
     * Bigger picture:
     * The list is where links are grouped, so the tests check that each risk gets exactly its own and that no
     * query runs without IDs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing the risk register")
    class ListRisks {

        /**
         * Purpose:
         * Pins that a linked risk carries its asset with criticality, its control KCTL-07, the requirement A.5.9
         * derived from it, its vulnerability and level CRITICAL, while an unlinked risk carries none and level LOW.
         *
         * Bigger picture:
         * A treatment plan reads the controls of a risk and the requirements they meet, so a wrong grouping would
         * point a review at the wrong control.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-09
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Each risk shows its own links, its level and the requirements its controls meet")
        void linkedAndBareRisk_eachShowsItsOwnLinksLevelAndDerivedRequirements() {
            // Arrange
            // The register holds KRSK-01 with score 16 and KRSK-02 with score 2.
            ComplianceRisk linkedRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").score(16)
                    .build();
            ComplianceRisk bareRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").score(2).build();
            List<UUID> riskIds = List.of(linkedRisk.getId(), bareRisk.getId());
            UUID requirementId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();
            // KRSK-01 is a scenario on AST-01 with protection levels MEDIUM, MEDIUM and LOW.
            ComplianceRiskAssetLinkProjection assetLink = mock(ComplianceRiskAssetLinkProjection.class);
            when(assetLink.getRiskId()).thenReturn(linkedRisk.getId());
            when(assetLink.getAssetKey()).thenReturn("AST-01");
            when(assetLink.getConfidentiality()).thenReturn(ComplianceAssetLevel.MEDIUM);
            when(assetLink.getIntegrity()).thenReturn(ComplianceAssetLevel.MEDIUM);
            when(assetLink.getAvailability()).thenReturn(ComplianceAssetLevel.LOW);
            // KRSK-01 is treated by control KCTL-07, which meets requirement A.5.9.
            ComplianceRiskRequirementLinkProjection requirementLink =
                    mock(ComplianceRiskRequirementLinkProjection.class);
            when(requirementLink.getRiskId()).thenReturn(linkedRisk.getId());
            when(requirementLink.getRequirementId()).thenReturn(requirementId);
            when(requirementLink.getCode()).thenReturn("A.5.9");
            ComplianceControlLinkProjection controlLink = mock(ComplianceControlLinkProjection.class);
            when(controlLink.getOwnerId()).thenReturn(linkedRisk.getId());
            when(controlLink.getControlId()).thenReturn(UUID.randomUUID());
            when(controlLink.getControlKey()).thenReturn("KCTL-07");
            when(controlLink.getOutcome()).thenReturn(ComplianceControlOutcome.PARTIAL);
            // The database answers these rows for the two risks, and one vulnerability behind KRSK-01.
            when(riskRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(linkedRisk, bareRisk));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, riskIds)).thenReturn(List.of(assetLink));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(List.of(requirementLink));
            when(riskRepository.findControlLinksByRiskIds(organizationId, riskIds)).thenReturn(List.of(controlLink));
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                    List.of(aVulnerabilityLink(linkedRisk.getId(), "KRSK-01", vulnerabilityId, 16));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(vulnerabilityLinks);

            // Act: the reader opens the risk register.
            List<ComplianceRiskListResponse> riskRows =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert
            // KRSK-01 is CRITICAL and shows AST-01 at MEDIUM, KCTL-07, A.5.9 and its vulnerability.
            ComplianceRiskListResponse linkedRow = riskRows.get(0);
            assertThat(linkedRow.level()).isEqualTo(ComplianceRiskLevel.CRITICAL);
            assertThat(linkedRow.assets()).extracting(ComplianceAssetSummaryResponse::key,
                    ComplianceAssetSummaryResponse::criticality).containsExactly(
                    tuple("AST-01", ComplianceAssetLevel.MEDIUM));
            assertThat(linkedRow.requirements()).extracting(ComplianceControlRequirementResponse::code)
                    .containsExactly("A.5.9");
            assertThat(linkedRow.controls()).extracting(ComplianceRequirementControlResponse::key)
                    .containsExactly("KCTL-07");
            assertThat(linkedRow.vulnerabilities()).extracting(ComplianceRiskVulnerabilityResponse::id)
                    .containsExactly(vulnerabilityId);
            // KRSK-02 is LOW and shows no link at all.
            ComplianceRiskListResponse bareRow = riskRows.get(1);
            assertThat(bareRow.level()).isEqualTo(ComplianceRiskLevel.LOW);
            assertThat(bareRow.assets()).isEmpty();
            assertThat(bareRow.requirements()).isEmpty();
            assertThat(bareRow.controls()).isEmpty();
            assertThat(bareRow.vulnerabilities()).isEmpty();
        }

        /**
         * Purpose:
         * Pins that a requirement met by controls of two different risks is listed once for each risk.
         *
         * Bigger picture:
         * Duplicates are removed per risk, so a requirement shared by two risks must not vanish from the second.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("A requirement met by controls of two risks is listed once for each risk")
        void sharedRequirement_isDeduplicatedPerRiskAndKeptOnBoth() {
            // Arrange
            // Both risks have two controls that meet the same requirement, so the rows arrive twice for each risk.
            ComplianceRisk firstRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").score(4).build();
            ComplianceRisk secondRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").score(4).build();
            List<UUID> riskIds = List.of(firstRisk.getId(), secondRisk.getId());
            UUID requirementId = UUID.randomUUID();
            when(riskRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(firstRisk, secondRisk));
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = List.of(
                    aRequirementLink(firstRisk.getId(), requirementId),
                    aRequirementLink(firstRisk.getId(), requirementId),
                    aRequirementLink(secondRisk.getId(), requirementId),
                    aRequirementLink(secondRisk.getId(), requirementId));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, riskIds)).thenReturn(requirementLinks);

            // Act: the reader opens the risk register.
            List<ComplianceRiskListResponse> riskRows =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert: each risk shows the requirement exactly once.
            assertThat(riskRows.get(0).requirements()).extracting(ComplianceControlRequirementResponse::id)
                    .containsExactly(requirementId);
            assertThat(riskRows.get(1).requirements()).extracting(ComplianceControlRequirementResponse::id)
                    .containsExactly(requirementId);
        }

        /**
         * Purpose:
         * Pins that an empty list answers empty without reading any links.
         *
         * Bigger picture:
         * An IN query with no risk IDs is wasted work, and on some databases invalid SQL.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        /**
         * Purpose:
         * Pins the reviewOverdue flag of each row on the Istanbul day: a risk never reviewed and one due on the UTC
         * day, which is yesterday in Istanbul, are overdue; one due on the Istanbul day is not.
         *
         * Bigger picture:
         * The register shows the server's overdue answer, so it must use the same business day as the overdue filter.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Each row is overdue when never reviewed or due before the Istanbul day, not when due on it")
        void nextReviewAroundTheBusinessDay_flagsOverdueOnTheIstanbulDay() {
            // Arrange: one risk never reviewed, one due on the UTC day of the clock, one due on the Istanbul day.
            ComplianceRisk neverReviewed = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").score(4)
                    .build();
            ComplianceRisk dueOnTheUtcDay = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").score(4)
                    .nextReviewOn(BUSINESS_TODAY.minusDays(1)).build();
            ComplianceRisk dueToday = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-03").score(4)
                    .nextReviewOn(BUSINESS_TODAY).build();
            when(riskRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(neverReviewed, dueOnTheUtcDay, dueToday));

            // Act: the reader opens the risk register.
            List<ComplianceRiskListResponse> riskRows =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert: the first two are overdue, the risk due on the Istanbul day is not.
            assertThat(riskRows).extracting(ComplianceRiskListResponse::key, ComplianceRiskListResponse::reviewOverdue)
                    .containsExactly(tuple("KRSK-01", true), tuple("KRSK-02", true), tuple("KRSK-03", false));
        }

        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("An empty register answers empty without reading any links")
        void noRisks_answersEmptyAndReadsNoLinks() {
            // Arrange: the organization has no risks.
            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act: the reader opens the risk register.
            List<ComplianceRiskListResponse> riskRows =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert
            // The register is empty.
            assertThat(riskRows).isEmpty();
            // No asset links were read.
            verify(riskRepository, never()).findAssetLinksByRiskIds(any(), anyCollection());
            // No owner positions were read.
            verify(organizationMemberQueryService, never()).findPositionsByUserIds(any(), anyCollection());
        }

        /**
         * Purpose:
         * Pins that each row shows its owner with the names and the position read for the whole list at once.
         *
         * Bigger picture:
         * The owner's position lives on the owner's membership, so a register of tens of risks must read the
         * positions in one call, never one per row, and an owner without a position shows none.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Each row shows its owner's names and positions, read once for the whole register")
        void ownedRisks_showTheOwnerAndPositionFromOneRead() {
            // Arrange
            // Ada, the CISO and DPO, owns KRSK-01 and KRSK-02; Grace, without a position, owns KRSK-03.
            User ada = User.builder().id(UUID.randomUUID()).build();
            ada.getProfile().setFirstName("Ada");
            ada.getProfile().setLastName("Lovelace");
            UUID graceId = UUID.randomUUID();
            ComplianceRisk firstRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").score(4)
                    .ownerId(ada.getId()).build();
            ComplianceRisk secondRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").score(4)
                    .ownerId(ada.getId()).build();
            ComplianceRisk thirdRisk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-03").score(4)
                    .ownerId(graceId).build();
            when(riskRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(firstRisk, secondRisk, thirdRisk));
            when(userQueryService.getUserEntitiesByIds(anyList())).thenReturn(List.of(ada));
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId,
                    List.of(ada.getId(), ada.getId(), graceId))).thenReturn(Map.of(ada.getId(), List.of(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO)));

            // Act: the reader opens the risk register.
            List<ComplianceRiskListResponse> riskRows =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert
            // Ada's risks name her and her positions.
            assertThat(riskRows.get(0).owner().id()).isEqualTo(ada.getId());
            assertThat(riskRows.get(0).owner().firstName()).isEqualTo("Ada");
            assertThat(riskRows.get(0).ownerPositions())
                    .containsExactly(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO);
            assertThat(riskRows.get(1).ownerPositions())
                    .containsExactly(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO);
            // Grace's risk keeps her id and shows no name and an empty list of positions.
            assertThat(riskRows.get(2).owner().id()).isEqualTo(graceId);
            assertThat(riskRows.get(2).owner().firstName()).isNull();
            assertThat(riskRows.get(2).ownerPositions()).isEmpty();
            // The positions were read once for the whole register.
            verify(organizationMemberQueryService, times(1)).findPositionsByUserIds(any(), anyCollection());
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskQueryServiceImpl#getRisk} reads one risk for its edit screen.
     *
     * Bigger picture:
     * The edit screen opens from this read, so it must carry the link IDs the save sends back and the version, and
     * a risk the organization does not have must read as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Reading one risk")
    class GetRisk {

        /**
         * Purpose:
         * Pins that a risk of the organization answers its detail with the IDs of its linked assets and its version.
         *
         * Bigger picture:
         * An update replaces the links with the IDs it sends, so the read must hand out the real link set.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An existing risk answers its detail with its link IDs and version")
        void riskExists_answersItsDetailWithLinkIdsAndVersion() {
            // Arrange
            // The organization has KRSK-03 at version 7, a scenario on one asset and linked to nothing else.
            UUID assetId = UUID.randomUUID();
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-03").score(4).version(7)
                    .build();
            when(riskRepository.findByIdAndOrganizationId(risk.getId(), organizationId)).thenReturn(Optional.of(risk));
            List<ComplianceRiskAssetLinkProjection> assetLinks = List.of(anAssetLink(risk.getId(), assetId));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, List.of(risk.getId()))).thenReturn(assetLinks);

            // Act: the reader opens the risk.
            ComplianceRiskDetailResponse riskDetail = service.getRisk(organizationId, risk.getId());

            // Assert: the detail names the risk, its one asset, no other link and version 7.
            assertThat(riskDetail.id()).isEqualTo(risk.getId());
            assertThat(riskDetail.key()).isEqualTo("KRSK-03");
            assertThat(riskDetail.assetIds()).containsExactly(assetId);
            assertThat(riskDetail.controlIds()).isEmpty();
            assertThat(riskDetail.vulnerabilityIds()).isEmpty();
            assertThat(riskDetail.version()).isEqualTo(7);
        }

        /**
         * Purpose:
         * Pins that a risk the organization does not have answers not found and reads no links.
         *
         * Bigger picture:
         * A risk of another organization, a deleted one and a missing one answer the same, so a caller cannot probe
         * IDs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk the organization does not have reads as not found, without reading links")
        void riskNotFound_throwsNotFoundAndReadsNoLinks() {
            // Arrange: the organization has no risk with this ID.
            UUID riskId = UUID.randomUUID();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: opening the risk fails as not found.
            assertThatThrownBy(() -> service.getRisk(organizationId, riskId)).isInstanceOf(NotFoundException.class);

            // Assert: no asset links were read.
            verify(riskRepository, never()).findAssetLinksByRiskIds(any(), anyCollection());
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskQueryServiceImpl#toDetailResponse} builds the detail of one risk.
     *
     * Bigger picture:
     * Every read and write of a risk answers this detail, so its link ID lists, derived requirements and severities must
     * match what the register shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Building the detail of a risk")
    class ToDetailResponse {

        /**
         * Purpose:
         * Pins that the detail lists the IDs of the stored asset, control and vulnerability links sorted by their
         * text form, so an ID starting with "ff" comes after one starting with "00".
         *
         * Bigger picture:
         * The edit screen sends these lists back unchanged as the full sets of the update and compares them with what
         * it read, so they need the order PostgreSQL gives UUIDs; Java's UUID order compares signed numbers and would
         * put the "ff" ID first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The asset, control and vulnerability IDs are sorted by their text form, as PostgreSQL sorts")
        void storedLinks_answersTheIdListsSortedByText() {
            // Arrange
            // The risk links an "ff" and a "00" asset, control and vulnerability, and the rows come "ff" first.
            UUID lowId = UUID.fromString("00000000-0000-4000-8000-000000000001");
            UUID highId = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            when(riskRepository.findByIdAndOrganizationId(risk.getId(), organizationId)).thenReturn(Optional.of(risk));
            List<ComplianceRiskAssetLinkProjection> assetLinks = List.of(anAssetLink(risk.getId(), highId),
                    anAssetLink(risk.getId(), lowId));
            List<ComplianceControlLinkProjection> controlLinks = List.of(
                    aControlLink(risk.getId(), highId, "KCTL-02"), aControlLink(risk.getId(), lowId, "KCTL-01"));
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks = List.of(
                    aVulnerabilityLink(risk.getId(), "KRSK-05", highId, 4),
                    aVulnerabilityLink(risk.getId(), "KRSK-05", lowId, 4));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, List.of(risk.getId()))).thenReturn(assetLinks);
            when(riskRepository.findControlLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(controlLinks);
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(vulnerabilityLinks);

            // Act: the reader opens the risk.
            ComplianceRiskDetailResponse riskDetail = service.getRisk(organizationId, risk.getId());

            // Assert: each list puts the "00" ID before the "ff" ID.
            assertThat(riskDetail.assetIds()).containsExactly(lowId, highId);
            assertThat(riskDetail.controlIds()).containsExactly(lowId, highId);
            assertThat(riskDetail.vulnerabilityIds()).containsExactly(lowId, highId);
        }

        /**
         * Purpose:
         * Pins that a risk without links, and one whose link sets were never loaded, both answer empty ID lists.
         *
         * Bigger picture:
         * A client sends the lists back as they came, so a null list would clear or break the next update.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk without links answers empty ID lists, never null")
        void noOrMissingLinkSets_answersEmptyIdLists() {
            // Arrange
            // One risk has no links; the other's link sets were never loaded.
            ComplianceRisk unlinkedRisk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            ComplianceRisk unloadedRisk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            unloadedRisk.setAssets(null);
            unloadedRisk.setControls(null);
            unloadedRisk.setVulnerabilities(null);

            // Act: the detail of each risk is built.
            ComplianceRiskDetailResponse unlinkedDetail = service.toDetailResponse(organizationId, unlinkedRisk);
            ComplianceRiskDetailResponse unloadedDetail = service.toDetailResponse(organizationId, unloadedRisk);

            // Assert: both details carry three empty ID lists.
            assertThat(unlinkedDetail.assetIds()).isNotNull().isEmpty();
            assertThat(unlinkedDetail.controlIds()).isNotNull().isEmpty();
            assertThat(unlinkedDetail.vulnerabilityIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.assetIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.controlIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.vulnerabilityIds()).isNotNull().isEmpty();
        }

        /**
         * Purpose:
         * Pins that a requirement met by two of the risk's controls is listed once, in the order of the requirement
         * links, next to the other requirement.
         *
         * Bigger picture:
         * A requirement applies to the risk once however many of its controls meet it, and a stable order keeps the
         * list from shuffling between reads.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A requirement met by two of the risk's controls is listed once, in link order")
        void requirementOfTwoControls_isListedOnceInLinkOrder() {
            // Arrange
            // The risk is treated by two controls; both meet the first requirement and the second meets another one,
            // so the requirement rows arrive as first, first, second.
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            UUID firstRequirementId = UUID.randomUUID();
            UUID secondRequirementId = UUID.randomUUID();
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = List.of(
                    aRequirementLink(risk.getId(), firstRequirementId),
                    aRequirementLink(risk.getId(), firstRequirementId),
                    aRequirementLink(risk.getId(), secondRequirementId));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(requirementLinks);

            // Act: the detail of the risk is built.
            ComplianceRiskDetailResponse riskDetail = service.toDetailResponse(organizationId, risk);

            // Assert: the first requirement shows once, followed by the second.
            assertThat(riskDetail.requirements()).extracting(ComplianceControlRequirementResponse::id)
                    .containsExactly(firstRequirementId, secondRequirementId);
        }

        /**
         * Purpose:
         * Pins that a risk with no control links answers no controls, no requirements and no control IDs.
         *
         * Bigger picture:
         * The requirements of a risk follow from its controls, so a risk treated by none has none.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A risk without controls answers empty controls, requirements and control IDs")
        void noControlLinks_answersNoControlsAndNoRequirements() {
            // Arrange: a risk the database holds no control or requirement row for.
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();

            // Act: the detail of the risk is built.
            ComplianceRiskDetailResponse riskDetail = service.toDetailResponse(organizationId, risk);

            // Assert: all three are empty, never null.
            assertThat(riskDetail.controls()).isNotNull().isEmpty();
            assertThat(riskDetail.requirements()).isNotNull().isEmpty();
            assertThat(riskDetail.controlIds()).isNotNull().isEmpty();
        }

        /**
         * Purpose:
         * Pins the reviewOverdue flag of the detail on the Istanbul day: due today is not overdue, due the day before
         * is.
         *
         * Bigger picture:
         * The detail answers every write too, so the flag a client shows after a review follows the business day.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A risk due on the Istanbul day is not overdue, one due the day before is")
        void nextReviewOnTheBusinessDay_isNotOverdue() {
            // Arrange: a risk due on the Istanbul day and one due the day before, the UTC day of the clock.
            ComplianceRisk dueToday = ComplianceRisk.builder().id(UUID.randomUUID()).score(4)
                    .nextReviewOn(BUSINESS_TODAY).build();
            ComplianceRisk dueYesterday = ComplianceRisk.builder().id(UUID.randomUUID()).score(4)
                    .nextReviewOn(BUSINESS_TODAY.minusDays(1)).build();

            // Act: the detail of each risk is built.
            ComplianceRiskDetailResponse dueTodayDetail = service.toDetailResponse(organizationId, dueToday);
            ComplianceRiskDetailResponse dueYesterdayDetail = service.toDetailResponse(organizationId, dueYesterday);

            // Assert: only the risk due before the Istanbul day is overdue.
            assertThat(dueTodayDetail.reviewOverdue()).isFalse();
            assertThat(dueYesterdayDetail.reviewOverdue()).isTrue();
        }

        /**
         * Purpose:
         * Pins that a linked vulnerability carries the severity band of its impact score: 9.1 is CRITICAL.
         *
         * Bigger picture:
         * The risk shows the same severity the vulnerability register shows for the same score, so the two screens
         * never disagree.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A linked vulnerability carries the severity band of its impact score")
        void vulnerabilityLink_carriesTheSeverityOfItsImpactScore() {
            // Arrange: the risk is enabled by one vulnerability with impact score 9.1.
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            UUID vulnerabilityId = UUID.randomUUID();
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                    List.of(aVulnerabilityLink(risk.getId(), "KRSK-04", vulnerabilityId, 4));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(vulnerabilityLinks);

            // Act: the detail of the risk is built.
            ComplianceRiskDetailResponse riskDetail = service.toDetailResponse(organizationId, risk);

            // Assert: the vulnerability shows as CRITICAL.
            assertThat(riskDetail.vulnerabilities()).extracting(ComplianceRiskVulnerabilityResponse::id,
                    ComplianceRiskVulnerabilityResponse::severity).containsExactly(
                    tuple(vulnerabilityId, VulnerabilitySeverity.CRITICAL));
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskQueryServiceImpl#getVulnerabilityIds} answers the vulnerability list filter.
     *
     * Bigger picture:
     * The vulnerability screens must not read compliance tables, so they ask this service for a risk's links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing the vulnerabilities behind a risk")
    class GetVulnerabilityIds {

        /**
         * Purpose:
         * Pins that the vulnerability IDs of one risk come from its link rows.
         *
         * Bigger picture:
         * The vulnerability list filters by risk with these IDs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk answers the IDs of the vulnerabilities linked to it")
        void linkedRisk_answersTheIdsLinkedToIt() {
            // Arrange: the risk is linked to one vulnerability.
            UUID riskId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                    List.of(aVulnerabilityLink(riskId, "KRSK-01", vulnerabilityId, 4));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(riskId)))
                    .thenReturn(vulnerabilityLinks);

            // Act: the vulnerability list asks for the risk's vulnerabilities.
            List<UUID> vulnerabilityIds = service.getVulnerabilityIds(organizationId, riskId);

            // Assert: the one linked vulnerability is answered.
            assertThat(vulnerabilityIds).containsExactly(vulnerabilityId);
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskQueryServiceImpl#getRisksByVulnerabilityIds} answers the vulnerability screens.
     *
     * Bigger picture:
     * Each vulnerability shows the risks it enables, read from here instead of the compliance tables.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing the risks each vulnerability enables")
    class GetRisksByVulnerabilityIds {

        /**
         * Purpose:
         * Pins that risk summaries are grouped under their vulnerability in row order with their levels, and a
         * vulnerability without risks has no entry.
         *
         * Bigger picture:
         * Each vulnerability shows the risks it enables, so a summary under the wrong vulnerability would misstate
         * its impact.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Risk summaries are grouped under their vulnerability, and one without risks has no entry")
        void twoVulnerabilities_groupsTheSummariesByVulnerability() {
            // Arrange
            // KRSK-01 (score 20) and KRSK-02 (score 7) sit behind the first vulnerability; the second has none.
            UUID firstVulnerabilityId = UUID.randomUUID();
            UUID secondVulnerabilityId = UUID.randomUUID();
            List<UUID> vulnerabilityIds = List.of(firstVulnerabilityId, secondVulnerabilityId);
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks = List.of(
                    aVulnerabilityLink(UUID.randomUUID(), "KRSK-01", firstVulnerabilityId, 20),
                    aVulnerabilityLink(UUID.randomUUID(), "KRSK-02", firstVulnerabilityId, 7));
            when(riskRepository.findVulnerabilityLinksByVulnerabilityIds(organizationId, vulnerabilityIds))
                    .thenReturn(vulnerabilityLinks);

            // Act: the vulnerability screen asks for the risks of both vulnerabilities.
            Map<UUID, List<ComplianceRiskSummaryResponse>> risksByVulnerability =
                    service.getRisksByVulnerabilityIds(organizationId, vulnerabilityIds);

            // Assert
            // The first vulnerability shows KRSK-01 as CRITICAL, then KRSK-02 as MEDIUM.
            assertThat(risksByVulnerability.get(firstVulnerabilityId)).extracting(ComplianceRiskSummaryResponse::key,
                    ComplianceRiskSummaryResponse::level).containsExactly(
                    tuple("KRSK-01", ComplianceRiskLevel.CRITICAL),
                    tuple("KRSK-02", ComplianceRiskLevel.MEDIUM));
            // The second vulnerability has no entry.
            assertThat(risksByVulnerability).doesNotContainKey(secondVulnerabilityId);
        }

        /**
         * Purpose:
         * Pins that no vulnerability IDs answer an empty map without a query.
         *
         * Bigger picture:
         * An empty vulnerability page must not run an IN query with no IDs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("No vulnerability IDs answer an empty map without a query")
        void noIds_answersEmptyAndReadsNothing() {
            // Act: the vulnerability screen asks with no vulnerability IDs.
            Map<UUID, List<ComplianceRiskSummaryResponse>> risksByVulnerability =
                    service.getRisksByVulnerabilityIds(organizationId, List.of());

            // Assert
            // The answer is empty.
            assertThat(risksByVulnerability).isEmpty();
            // No link rows were read.
            verify(riskRepository, never()).findVulnerabilityLinksByVulnerabilityIds(any(), anyCollection());
        }
    }

    @Nested
    @DisplayName("Reading risks by ID for another domain")
    class GetEntitiesByIds {

        @Test
        @DisplayName("Only the live risks of the organization are returned, by number")
        void mixedRisks_returnsThoseOfTheOrganizationByNumber() {
            // Arrange: two risks of the organization out of order and one of another organization.
            ComplianceRisk second = ComplianceRisk.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .number(2).key("KRSK-02").build();
            ComplianceRisk first = ComplianceRisk.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .number(1).key("KRSK-01").build();
            ComplianceRisk foreign = ComplianceRisk.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .number(1).key("KRSK-01").build();
            when(riskRepository.findAllById(anyCollection())).thenReturn(List.of(second, foreign, first));

            // Act
            List<ComplianceRisk> result = service.getEntitiesByIds(organizationId,
                    List.of(second.getId(), foreign.getId(), first.getId()));

            // Assert
            assertThat(result).containsExactly(first, second);
        }

        @Test
        @DisplayName("No IDs read no risks")
        void noIds_returnsEmptyWithoutQuery() {
            // Act
            List<ComplianceRisk> result = service.getEntitiesByIds(organizationId, List.of());

            // Assert
            assertThat(result).isEmpty();
            verify(riskRepository, never()).findAllById(anyCollection());
        }
    }
}
