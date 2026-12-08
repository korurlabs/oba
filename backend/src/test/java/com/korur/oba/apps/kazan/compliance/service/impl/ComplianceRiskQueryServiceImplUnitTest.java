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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins the risk reads: a list reads each link type in one query for all its risks and gives every risk its own links,
 * its level and the controls derived from its requirements, and the vulnerability domain reads risk IDs and summaries
 * from here.
 *
 * Bigger picture:
 * The risk register is read on every visit, so it must not query once per risk, and the controls of a risk follow from
 * the requirements it maps to, never from a separate link.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading compliance risks")
class ComplianceRiskQueryServiceImplUnitTest {

    // The organization whose risks every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the risks and their asset, requirement and vulnerability links.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers the controls that fulfil the linked requirements.
    @Mock
    private ComplianceControlRepository controlRepository;

    // The service under test, with the real mappers, calculators, grouper and sort resolver.
    private ComplianceRiskQueryServiceImpl service;

    // Answers the last editors of the listed risks.
    @Mock
    private UserQueryService userQueryService;

    // Unused by the reads; the real risk validator needs it for the requirement checks of a write.
    @Mock
    private ComplianceRequirementRepository requirementRepository;

    // Receives the not-found line of a risk read.
    @Mock
    private LoggingService loggingService;

    /**
     * Purpose:
     * Builds the service with mocked repositories and the real mappers, calculators, link grouper, sort resolver and
     * risk validator.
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
        service = new ComplianceRiskQueryServiceImpl(riskRepository, controlRepository,
                Mappers.getMapper(ComplianceRiskMapper.class), Mappers.getMapper(ComplianceAssetMapper.class),
                new ComplianceRiskLevelCalculator(loggingService), new ComplianceAssetCriticalityCalculator(),
                new ComplianceLinkGrouper(), new ComplianceUserLookup(userQueryService),
                new SortResolver(new LoggingService()),
                new ComplianceRiskValidator(riskRepository, requirementRepository, Clock.systemUTC(), loggingService),
                loggingService);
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
     * Builds one row of the risk to requirement join.
     *
     * Bigger picture:
     * The controls of a risk are derived from these rows, so the tests that check the derivation build them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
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
     * Builds one row of the requirement to control join, for a control with outcome PASS.
     *
     * Bigger picture:
     * The controls of a risk are picked from these rows by the risk's requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requirementId ID of the requirement the control meets
     * @param controlId ID of the control
     * @param controlKey key of the control
     * @return the link row
     */
    private static ComplianceRequirementControlLinkProjection aControlLink(UUID requirementId, UUID controlId,
                                                                           String controlKey) {
        ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
        lenient().when(link.getRequirementId()).thenReturn(requirementId);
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
         * Pins that a linked risk carries its asset with criticality, its requirement A.5.9, the control KCTL-07
         * derived from it, its vulnerability and level CRITICAL, while an unlinked risk carries none and level LOW.
         *
         * Bigger picture:
         * A treatment plan reads the controls of a risk from its requirements, so a wrong grouping would point a
         * review at the wrong control.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Each risk shows its own links, its level and the controls its requirements derive")
        void linkedAndBareRisk_eachShowsItsOwnLinksLevelAndDerivedControls() {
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
            // KRSK-01 maps to requirement A.5.9, which control KCTL-07 meets.
            ComplianceRiskRequirementLinkProjection requirementLink =
                    mock(ComplianceRiskRequirementLinkProjection.class);
            when(requirementLink.getRiskId()).thenReturn(linkedRisk.getId());
            when(requirementLink.getRequirementId()).thenReturn(requirementId);
            when(requirementLink.getCode()).thenReturn("A.5.9");
            ComplianceRequirementControlLinkProjection controlLink =
                    mock(ComplianceRequirementControlLinkProjection.class);
            when(controlLink.getRequirementId()).thenReturn(requirementId);
            when(controlLink.getControlId()).thenReturn(UUID.randomUUID());
            when(controlLink.getControlKey()).thenReturn("KCTL-07");
            when(controlLink.getOutcome()).thenReturn(ComplianceControlOutcome.PARTIAL);
            // The database answers these rows for the two risks, and one vulnerability behind KRSK-01.
            when(riskRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(linkedRisk, bareRisk));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, riskIds)).thenReturn(List.of(assetLink));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(List.of(requirementLink));
            when(controlRepository.findRequirementLinks(organizationId, Set.of(requirementId)))
                    .thenReturn(List.of(controlLink));
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                    List.of(aVulnerabilityLink(linkedRisk.getId(), "KRSK-01", vulnerabilityId, 16));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(vulnerabilityLinks);

            // Act: the reader opens the risk register.
            List<ComplianceRiskListResponse> riskRows =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert
            // KRSK-01 is CRITICAL and shows AST-01 at MEDIUM, A.5.9, KCTL-07 and its vulnerability.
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
         * Pins that a risk list without requirement links reads no controls.
         *
         * Bigger picture:
         * An IN query with no requirement IDs is wasted work, and on some databases invalid SQL.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Risks without requirement links read no controls")
        void noRequirementLinks_readsNoControls() {
            // Arrange: the register holds one risk without requirement links.
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(5).build();
            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(risk));

            // Act: the reader opens the risk register.
            service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            // Assert: no control links were read.
            verify(controlRepository, never()).findRequirementLinks(any(), anyCollection());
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
            assertThat(riskDetail.requirementIds()).isEmpty();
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
     * Every read and write of a risk answers this detail, so its link ID lists, derived controls and severities must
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
         * Pins that the detail lists the IDs of the stored asset, requirement and vulnerability links sorted by their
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
        @DisplayName("The asset, requirement and vulnerability IDs are sorted by their text form, as PostgreSQL sorts")
        void storedLinks_answersTheIdListsSortedByText() {
            // Arrange
            // The risk links an "ff" and a "00" asset, requirement and vulnerability, and the rows come "ff" first.
            UUID lowId = UUID.fromString("00000000-0000-4000-8000-000000000001");
            UUID highId = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            when(riskRepository.findByIdAndOrganizationId(risk.getId(), organizationId)).thenReturn(Optional.of(risk));
            List<ComplianceRiskAssetLinkProjection> assetLinks = List.of(anAssetLink(risk.getId(), highId),
                    anAssetLink(risk.getId(), lowId));
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = List.of(
                    aRequirementLink(risk.getId(), highId), aRequirementLink(risk.getId(), lowId));
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks = List.of(
                    aVulnerabilityLink(risk.getId(), "KRSK-05", highId, 4),
                    aVulnerabilityLink(risk.getId(), "KRSK-05", lowId, 4));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, List.of(risk.getId()))).thenReturn(assetLinks);
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(requirementLinks);
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(vulnerabilityLinks);

            // Act: the reader opens the risk.
            ComplianceRiskDetailResponse riskDetail = service.getRisk(organizationId, risk.getId());

            // Assert: each list puts the "00" ID before the "ff" ID.
            assertThat(riskDetail.assetIds()).containsExactly(lowId, highId);
            assertThat(riskDetail.requirementIds()).containsExactly(lowId, highId);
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
            unloadedRisk.setRequirements(null);
            unloadedRisk.setVulnerabilities(null);

            // Act: the detail of each risk is built.
            ComplianceRiskDetailResponse unlinkedDetail = service.toDetailResponse(organizationId, unlinkedRisk);
            ComplianceRiskDetailResponse unloadedDetail = service.toDetailResponse(organizationId, unloadedRisk);

            // Assert: both details carry three empty ID lists.
            assertThat(unlinkedDetail.assetIds()).isNotNull().isEmpty();
            assertThat(unlinkedDetail.requirementIds()).isNotNull().isEmpty();
            assertThat(unlinkedDetail.vulnerabilityIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.assetIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.requirementIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.vulnerabilityIds()).isNotNull().isEmpty();
        }

        /**
         * Purpose:
         * Pins that a control meeting two of the risk's requirements is listed once, in the order of the control
         * links, next to the other control.
         *
         * Bigger picture:
         * One control treats the risk once however many of its requirements it meets, and a stable order keeps the
         * list from shuffling between reads.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A control meeting two of the risk's requirements is listed once, in link order")
        void controlOfTwoRequirements_isListedOnceInLinkOrder() {
            // Arrange
            // The risk maps to two requirements; KCTL-01 meets both and KCTL-02 meets the second.
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            UUID firstRequirementId = UUID.randomUUID();
            UUID secondRequirementId = UUID.randomUUID();
            UUID firstControlId = UUID.randomUUID();
            UUID secondControlId = UUID.randomUUID();
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = List.of(
                    aRequirementLink(risk.getId(), firstRequirementId),
                    aRequirementLink(risk.getId(), secondRequirementId));
            List<ComplianceRequirementControlLinkProjection> controlLinks = List.of(
                    aControlLink(firstRequirementId, firstControlId, "KCTL-01"),
                    aControlLink(secondRequirementId, firstControlId, "KCTL-01"),
                    aControlLink(secondRequirementId, secondControlId, "KCTL-02"));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(requirementLinks);
            when(controlRepository.findRequirementLinks(organizationId,
                    Set.of(firstRequirementId, secondRequirementId))).thenReturn(controlLinks);

            // Act: the detail of the risk is built.
            ComplianceRiskDetailResponse riskDetail = service.toDetailResponse(organizationId, risk);

            // Assert: KCTL-01 shows once, followed by KCTL-02.
            assertThat(riskDetail.controls()).extracting(ComplianceRequirementControlResponse::id)
                    .containsExactly(firstControlId, secondControlId);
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

    /**
     * Purpose:
     * Pins the summaries other domains read by risk ID.
     *
     * Bigger picture:
     * A ticket may only link a live risk of its own organization, and a ticket page shows the linked risks
     * from one read, each with the level of its score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Reading risk summaries by ID")
    class GetSummariesByIds {

        /**
         * Purpose:
         * Pins that each live risk is filed under its ID with the level of its score.
         *
         * Bigger picture:
         * The level is derived from the score, so a ticket shows how serious the risk it treats is.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Each live risk is summarized under its ID with the level of its score, in number order")
        void liveRisks_summarizesEachUnderItsId() {
            // Arrange
            ComplianceRisk critical = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").title("Leak")
                    .score(20).build();
            ComplianceRisk medium = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").title("Outage")
                    .score(7).build();
            List<UUID> ids = List.of(medium.getId(), critical.getId());
            when(riskRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids))
                    .thenReturn(List.of(critical, medium));

            // Act: another domain asks for both summaries.
            Map<UUID, ComplianceRiskSummaryResponse> summaries = service.getSummariesByIds(organizationId, ids);

            // Assert
            // Both are filed under their ID, in the order of the query.
            assertThat(summaries.keySet()).containsExactly(critical.getId(), medium.getId());
            // Each summary carries its key, title and the level of its score.
            assertThat(summaries.values()).extracting(ComplianceRiskSummaryResponse::key,
                    ComplianceRiskSummaryResponse::title, ComplianceRiskSummaryResponse::level).containsExactly(
                    tuple("KRSK-01", "Leak", ComplianceRiskLevel.CRITICAL),
                    tuple("KRSK-02", "Outage", ComplianceRiskLevel.MEDIUM));
        }

        /**
         * Purpose:
         * Pins that an ID the repository does not return has no entry.
         *
         * Bigger picture:
         * A foreign or deleted risk is absent from the query, and the ticket validator treats a missing
         * entry as a refused link.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A foreign or deleted risk has no entry")
        void unknownId_hasNoEntry() {
            // Arrange
            UUID foreignId = UUID.randomUUID();
            when(riskRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, List.of(foreignId)))
                    .thenReturn(List.of());

            // Act: the validator asks about an ID of another organization.
            Map<UUID, ComplianceRiskSummaryResponse> summaries = service.getSummariesByIds(organizationId,
                    List.of(foreignId));

            // Assert
            // Nothing is filed for it.
            assertThat(summaries).isEmpty();
        }

        /**
         * Purpose:
         * Pins that no IDs answer an empty map without a query.
         *
         * Bigger picture:
         * A page of tickets without links must not run an IN query with no values.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("No IDs answer an empty map without a query")
        void noIds_answersEmptyAndReadsNothing() {
            // Act: a page without linked tickets asks with no IDs.
            Map<UUID, ComplianceRiskSummaryResponse> summaries = service.getSummariesByIds(organizationId, List.of());

            // Assert
            // The answer is empty.
            assertThat(summaries).isEmpty();
            // The repository was not asked.
            verify(riskRepository, never()).findByOrganizationIdAndIdInOrderByNumberAsc(any(), anyCollection());
        }
    }
}
