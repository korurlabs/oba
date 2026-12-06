package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the evidence reads: a list reads the controls of all its items in one query and gives each item only its own,
 * and the attachment access rule and the backup domain read single facts from here.
 *
 * Bigger picture:
 * Evidence is what proves a control in an audit, so each item must show exactly the controls it proves, and other
 * domains ask this service instead of reading the evidence tables themselves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceEvidenceQueryServiceImplUnitTest {

    // The organization whose evidence every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the evidence items, their control links and the backup source check.
    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    // Finds a live evidence item by ID.
    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

    // The service under test, with the real mapper, link grouper and sort resolver.
    private ComplianceEvidenceQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocked repository and validator and the real mapper, link grouper and sort resolver.
     *
     * Bigger picture:
     * Only the database and the lookup are mocked, so the test pins the grouping the client actually gets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceEvidenceQueryServiceImpl(evidenceRepository,
                Mappers.getMapper(ComplianceEvidenceMapper.class), evidenceValidator, new ComplianceLinkGrouper(),
                new SortResolver(new LoggingService()));
    }

    /**
     * Purpose:
     * Pins that a listed item carries only the controls linked to it and an item without links carries none.
     *
     * Bigger picture:
     * A control shown under the wrong item would claim proof that does not exist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @SuppressWarnings("unchecked")
    @Test
    void listEvidence_eachItemGetsItsOwnControls() {
        ComplianceEvidence linked = ComplianceEvidence.builder().id(UUID.randomUUID()).key("EVD-01")
                .type(ComplianceEvidenceType.FILE).build();
        ComplianceEvidence bare = ComplianceEvidence.builder().id(UUID.randomUUID()).key("EVD-02")
                .type(ComplianceEvidenceType.FILE).build();
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(linked.getId());
        when(link.getControlKey()).thenReturn("KCTL-03");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(linked, bare));
        when(evidenceRepository.findControlLinksByEvidenceIds(organizationId, List.of(linked.getId(), bare.getId())))
                .thenReturn(List.of(link));

        List<ComplianceEvidenceResponse> responses = service.listEvidence(organizationId,
                new ComplianceEvidenceQueryRequest());

        assertThat(responses.get(0).controls()).extracting(ComplianceRequirementControlResponse::key)
                .containsExactly("KCTL-03");
        assertThat(responses.get(1).controls()).isEmpty();
    }

    /**
     * Purpose:
     * Pins that an empty list answers empty without reading any control links.
     *
     * Bigger picture:
     * An IN query with no IDs is wasted work, and on some databases invalid SQL.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @SuppressWarnings("unchecked")
    @Test
    void listEvidence_noItems_readsNoControls() {
        when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listEvidence(organizationId, new ComplianceEvidenceQueryRequest())).isEmpty();

        verify(evidenceRepository, never()).findControlLinksByEvidenceIds(any(), anyCollection());
    }

    /**
     * Purpose:
     * Pins that the entity lookup by ID goes through the validator and answers its result.
     *
     * Bigger picture:
     * The attachment access rule uses this lookup, so a deleted item reads as missing there too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getEntityById_asksTheValidator() {
        UUID evidenceId = UUID.randomUUID();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
        when(evidenceValidator.ensureEvidenceExistsById(evidenceId)).thenReturn(evidence);

        assertThat(service.getEntityById(evidenceId)).isSameAs(evidence);
    }

    /**
     * Purpose:
     * Pins that the backup source check answers what the repository finds for the organization and source.
     *
     * Bigger picture:
     * The backup domain refuses to delete a source whose runs still prove a control, and asks here instead of reading
     * compliance tables.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void isBackupSourceInUse_readsTheRepository() {
        UUID sourceId = UUID.randomUUID();
        when(evidenceRepository.existsByOrganizationIdAndBackupRun_SourceId(organizationId, sourceId))
                .thenReturn(true);

        assertThat(service.isBackupSourceInUse(organizationId, sourceId)).isTrue();
    }
}
