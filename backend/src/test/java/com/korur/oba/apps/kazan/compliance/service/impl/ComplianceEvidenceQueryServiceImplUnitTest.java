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
 * The evidence reads: a list reads the controls of all its items in one query and
 * gives each item its own; the attachment access rule and the backup domain read
 * single facts from here.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceEvidenceQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

    private ComplianceEvidenceQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceEvidenceQueryServiceImpl(evidenceRepository,
                Mappers.getMapper(ComplianceEvidenceMapper.class), evidenceValidator, new ComplianceLinkGrouper(),
                new SortResolver(new LoggingService()));
    }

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

    @SuppressWarnings("unchecked")
    @Test
    void listEvidence_noItems_readsNoControls() {
        when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listEvidence(organizationId, new ComplianceEvidenceQueryRequest())).isEmpty();

        verify(evidenceRepository, never()).findControlLinksByEvidenceIds(any(), anyCollection());
    }

    @Test
    void getEntityById_asksTheValidator() {
        UUID evidenceId = UUID.randomUUID();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
        when(evidenceValidator.ensureEvidenceExistsById(evidenceId)).thenReturn(evidence);

        assertThat(service.getEntityById(evidenceId)).isSameAs(evidence);
    }

    @Test
    void isBackupSourceInUse_readsTheRepository() {
        UUID sourceId = UUID.randomUUID();
        when(evidenceRepository.existsByOrganizationIdAndBackupRun_SourceId(organizationId, sourceId))
                .thenReturn(true);

        assertThat(service.isBackupSourceInUse(organizationId, sourceId)).isTrue();
    }
}
