package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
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
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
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
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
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
                new ComplianceRiskValidator(riskRepository, requirementRepository, Clock.systemUTC(), loggingService));
    }

    /**
     * Purpose:
     * Mocks one row of the risk to vulnerability join, for an open KVE-01 with impact score 9.1.
     *
     * Bigger picture:
     * Both the risk list and the vulnerability domain read this projection, so one helper serves both sides.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param riskId ID of the risk
     * @param riskKey key of the risk
     * @param vulnerabilityId ID of the vulnerability
     * @param score risk score, likelihood times impact
     * @return the mocked link row
     */
    private static ComplianceRiskVulnerabilityLinkProjection vulnerabilityLink(UUID riskId, String riskKey,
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
     * Mocks one row of the risk to requirement join.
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
     * @return the mocked link row
     */
    private static ComplianceRiskRequirementLinkProjection requirementLink(UUID riskId, UUID requirementId) {
        ComplianceRiskRequirementLinkProjection link = mock(ComplianceRiskRequirementLinkProjection.class);
        lenient().when(link.getRiskId()).thenReturn(riskId);
        lenient().when(link.getRequirementId()).thenReturn(requirementId);
        return link;
    }

    /**
     * Purpose:
     * Mocks one row of the requirement to control join, for a control with outcome PASS.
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
     * @return the mocked link row
     */
    private static ComplianceRequirementControlLinkProjection controlLink(UUID requirementId, UUID controlId,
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
     * Groups the tests of the risk list.
     *
     * Bigger picture:
     * The list is where links are grouped, so the tests check that each risk gets exactly its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class ListRisks {

        /**
         * Purpose:
         * Pins that a linked risk carries its asset with criticality, its requirement A.5.9, the control KCTL-07
         * derived from it, its vulnerability and level CRITICAL, while an unlinked risk carries none and level LOW.
         *
         * Bigger picture:
         * A treatment plan reads the controls of a risk from its requirements, so a wrong grouping would point a review
         * at the wrong control.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @SuppressWarnings("unchecked")
        @Test
        void eachRiskGetsItsOwnLinksLevelAndDerivedControls() {
            ComplianceRisk linked = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").score(16).build();
            ComplianceRisk bare = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").score(2).build();
            List<UUID> riskIds = List.of(linked.getId(), bare.getId());
            UUID requirementId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();

            ComplianceRiskAssetLinkProjection assetLink = mock(ComplianceRiskAssetLinkProjection.class);
            when(assetLink.getRiskId()).thenReturn(linked.getId());
            when(assetLink.getAssetKey()).thenReturn("AST-01");
            when(assetLink.getConfidentiality()).thenReturn(ComplianceAssetLevel.MEDIUM);
            when(assetLink.getIntegrity()).thenReturn(ComplianceAssetLevel.MEDIUM);
            when(assetLink.getAvailability()).thenReturn(ComplianceAssetLevel.LOW);
            ComplianceRiskRequirementLinkProjection requirementLink =
                    mock(ComplianceRiskRequirementLinkProjection.class);
            when(requirementLink.getRiskId()).thenReturn(linked.getId());
            when(requirementLink.getRequirementId()).thenReturn(requirementId);
            when(requirementLink.getCode()).thenReturn("A.5.9");
            ComplianceRequirementControlLinkProjection controlLink =
                    mock(ComplianceRequirementControlLinkProjection.class);
            when(controlLink.getRequirementId()).thenReturn(requirementId);
            when(controlLink.getControlId()).thenReturn(UUID.randomUUID());
            when(controlLink.getControlKey()).thenReturn("KCTL-07");
            when(controlLink.getOutcome()).thenReturn(ComplianceControlOutcome.PARTIAL);

            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(linked, bare));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, riskIds)).thenReturn(List.of(assetLink));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(List.of(requirementLink));
            when(controlRepository.findRequirementLinks(organizationId, Set.of(requirementId)))
                    .thenReturn(List.of(controlLink));
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                    List.of(vulnerabilityLink(linked.getId(), "KRSK-01", vulnerabilityId, 16));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(vulnerabilityLinks);

            List<ComplianceRiskListResponse> responses =
                    service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            ComplianceRiskListResponse first = responses.get(0);
            assertThat(first.level()).isEqualTo(ComplianceRiskLevel.CRITICAL);
            assertThat(first.assets()).extracting(ComplianceAssetSummaryResponse::key,
                    ComplianceAssetSummaryResponse::criticality).containsExactly(
                    tuple("AST-01", ComplianceAssetLevel.MEDIUM));
            assertThat(first.requirements()).extracting(ComplianceControlRequirementResponse::code)
                    .containsExactly("A.5.9");
            assertThat(first.controls()).extracting(ComplianceRequirementControlResponse::key)
                    .containsExactly("KCTL-07");
            assertThat(first.vulnerabilities()).extracting(ComplianceRiskVulnerabilityResponse::id)
                    .containsExactly(vulnerabilityId);
            ComplianceRiskListResponse second = responses.get(1);
            assertThat(second.level()).isEqualTo(ComplianceRiskLevel.LOW);
            assertThat(second.assets()).isEmpty();
            assertThat(second.requirements()).isEmpty();
            assertThat(second.controls()).isEmpty();
            assertThat(second.vulnerabilities()).isEmpty();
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
         * @updated 2026-12-06
         */
        @SuppressWarnings("unchecked")
        @Test
        void noRequirementLinks_readsNoControls() {
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(5).build();
            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(risk));

            service.listRisks(organizationId, new ComplianceRiskQueryRequest());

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
         * @updated 2026-12-06
         */
        @SuppressWarnings("unchecked")
        @Test
        void noRisks_readsNoLinks() {
            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            assertThat(service.listRisks(organizationId, new ComplianceRiskQueryRequest())).isEmpty();

            verify(riskRepository, never()).findAssetLinksByRiskIds(any(), anyCollection());
        }
    }

    /**
     * Purpose:
     * Groups the tests of reading one risk.
     *
     * Bigger picture:
     * The edit screen opens from this read, so it must carry the same links as the list, the link IDs the save
     * sends back and the version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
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
         * @updated 2026-12-06
         */
        @Test
        void riskExists_returnsItsDetailWithLinkIdsAndVersion() {
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-03").score(4).version(7)
                    .build();
            risk.getAssets().add(asset);
            when(riskRepository.findByIdAndOrganizationId(risk.getId(), organizationId)).thenReturn(Optional.of(risk));

            ComplianceRiskDetailResponse response = service.getRisk(organizationId, risk.getId());

            assertThat(response.id()).isEqualTo(risk.getId());
            assertThat(response.key()).isEqualTo("KRSK-03");
            assertThat(response.assetIds()).containsExactly(asset.getId());
            assertThat(response.requirementIds()).isEmpty();
            assertThat(response.vulnerabilityIds()).isEmpty();
            assertThat(response.version()).isEqualTo(7);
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
         * @updated 2026-12-06
         */
        @Test
        void riskNotFound_throwsNotFoundException() {
            UUID riskId = UUID.randomUUID();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getRisk(organizationId, riskId)).isInstanceOf(NotFoundException.class);

            verify(riskRepository, never()).findAssetLinksByRiskIds(any(), anyCollection());
        }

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
        void storedLinks_answersTheIdListsSortedByText() {
            UUID low = UUID.fromString("00000000-0000-4000-8000-000000000001");
            UUID high = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            risk.getAssets().add(ComplianceAsset.builder().id(high).build());
            risk.getAssets().add(ComplianceAsset.builder().id(low).build());
            risk.getRequirements().add(ComplianceRequirement.builder().id(high).build());
            risk.getRequirements().add(ComplianceRequirement.builder().id(low).build());
            risk.getVulnerabilities().add(Vulnerability.builder().id(high).build());
            risk.getVulnerabilities().add(Vulnerability.builder().id(low).build());
            when(riskRepository.findByIdAndOrganizationId(risk.getId(), organizationId)).thenReturn(Optional.of(risk));

            ComplianceRiskDetailResponse response = service.getRisk(organizationId, risk.getId());

            assertThat(response.assetIds()).containsExactly(low, high);
            assertThat(response.requirementIds()).containsExactly(low, high);
            assertThat(response.vulnerabilityIds()).containsExactly(low, high);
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
        void noOrMissingLinkSets_answersEmptyIdLists() {
            ComplianceRisk unlinked = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            ComplianceRisk unloaded = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            unloaded.setAssets(null);
            unloaded.setRequirements(null);
            unloaded.setVulnerabilities(null);

            ComplianceRiskDetailResponse empty = service.toDetailResponse(organizationId, unlinked);
            ComplianceRiskDetailResponse missing = service.toDetailResponse(organizationId, unloaded);

            assertThat(empty.assetIds()).isNotNull().isEmpty();
            assertThat(empty.requirementIds()).isNotNull().isEmpty();
            assertThat(empty.vulnerabilityIds()).isNotNull().isEmpty();
            assertThat(missing.assetIds()).isNotNull().isEmpty();
            assertThat(missing.requirementIds()).isNotNull().isEmpty();
            assertThat(missing.vulnerabilityIds()).isNotNull().isEmpty();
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
        void controlOfTwoRequirements_isListedOnceInLinkOrder() {
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            UUID firstRequirement = UUID.randomUUID();
            UUID secondRequirement = UUID.randomUUID();
            UUID firstControl = UUID.randomUUID();
            UUID secondControl = UUID.randomUUID();
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = List.of(
                    requirementLink(risk.getId(), firstRequirement), requirementLink(risk.getId(), secondRequirement));
            List<ComplianceRequirementControlLinkProjection> controlLinks = List.of(
                    controlLink(firstRequirement, firstControl, "KCTL-01"),
                    controlLink(secondRequirement, firstControl, "KCTL-01"),
                    controlLink(secondRequirement, secondControl, "KCTL-02"));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(requirementLinks);
            when(controlRepository.findRequirementLinks(organizationId, Set.of(firstRequirement, secondRequirement)))
                    .thenReturn(controlLinks);

            ComplianceRiskDetailResponse response = service.toDetailResponse(organizationId, risk);

            assertThat(response.controls()).extracting(ComplianceRequirementControlResponse::id)
                    .containsExactly(firstControl, secondControl);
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
        void vulnerabilityLink_carriesTheSeverityOfItsImpactScore() {
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(4).build();
            UUID vulnerabilityId = UUID.randomUUID();
            List<ComplianceRiskVulnerabilityLinkProjection> links =
                    List.of(vulnerabilityLink(risk.getId(), "KRSK-04", vulnerabilityId, 4));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(risk.getId())))
                    .thenReturn(links);

            ComplianceRiskDetailResponse response = service.toDetailResponse(organizationId, risk);

            assertThat(response.vulnerabilities()).extracting(ComplianceRiskVulnerabilityResponse::id,
                    ComplianceRiskVulnerabilityResponse::severity).containsExactly(
                    tuple(vulnerabilityId, VulnerabilitySeverity.CRITICAL));
        }
    }

    /**
     * Purpose:
     * Groups the reads the vulnerability domain makes.
     *
     * Bigger picture:
     * The vulnerability screens show linked risks but must not read compliance tables, so they ask this service.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class VulnerabilityReads {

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
         * @updated 2026-12-06
         */
        @Test
        void getVulnerabilityIds_returnsTheIdsLinkedToTheRisk() {
            UUID riskId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();
            List<ComplianceRiskVulnerabilityLinkProjection> links =
                    List.of(vulnerabilityLink(riskId, "KRSK-01", vulnerabilityId, 4));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(riskId))).thenReturn(links);

            assertThat(service.getVulnerabilityIds(organizationId, riskId)).containsExactly(vulnerabilityId);
        }

        /**
         * Purpose:
         * Pins that risk summaries are grouped under their vulnerability in row order with their levels, and a
         * vulnerability without risks has no entry.
         *
         * Bigger picture:
         * Each vulnerability shows the risks it enables, so a summary under the wrong vulnerability would misstate its
         * impact.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void getRisksByVulnerabilityIds_groupsTheSummariesByVulnerability() {
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            List<UUID> ids = List.of(first, second);
            List<ComplianceRiskVulnerabilityLinkProjection> links = List.of(
                    vulnerabilityLink(UUID.randomUUID(), "KRSK-01", first, 20),
                    vulnerabilityLink(UUID.randomUUID(), "KRSK-02", first, 7));
            when(riskRepository.findVulnerabilityLinksByVulnerabilityIds(organizationId, ids)).thenReturn(links);

            Map<UUID, List<ComplianceRiskSummaryResponse>> risks = service.getRisksByVulnerabilityIds(organizationId,
                    ids);

            assertThat(risks.get(first)).extracting(ComplianceRiskSummaryResponse::key,
                    ComplianceRiskSummaryResponse::level).containsExactly(
                    tuple("KRSK-01", ComplianceRiskLevel.CRITICAL),
                    tuple("KRSK-02", ComplianceRiskLevel.MEDIUM));
            assertThat(risks).doesNotContainKey(second);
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
         * @updated 2026-12-06
         */
        @Test
        void getRisksByVulnerabilityIds_noIds_readsNothing() {
            assertThat(service.getRisksByVulnerabilityIds(organizationId, List.of())).isEmpty();

            verify(riskRepository, never()).findVulnerabilityLinksByVulnerabilityIds(any(), anyCollection());
        }
    }
}
