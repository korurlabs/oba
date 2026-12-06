package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceEvidenceSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Implements the reads of an organization's evidence. A list reads the controls of
 * all listed items in one query, so the number of queries does not grow with the
 * number of items; the source, the collector and the last editor come with the
 * evidence row.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceEvidenceQueryServiceImpl implements ComplianceEvidenceQueryService {

    private final ComplianceEvidenceRepository evidenceRepository;
    private final ComplianceEvidenceMapper evidenceMapper;
    private final ComplianceEvidenceValidator evidenceValidator;
    private final ComplianceLinkGrouper linkGrouper;
    private final SortResolver sortResolver;

    @Override
    public List<ComplianceEvidenceResponse> listEvidence(UUID organizationId, ComplianceEvidenceQueryRequest query) {
        List<ComplianceEvidence> evidence = evidenceRepository.findAll(
                ComplianceEvidenceSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toResponses(organizationId, evidence);
    }

    @Override
    public ComplianceEvidenceResponse toResponse(UUID organizationId, ComplianceEvidence evidence) {
        return toResponses(organizationId, List.of(evidence)).get(0);
    }

    @Override
    public ComplianceEvidence getEntityById(UUID evidenceId) {
        return evidenceValidator.ensureEvidenceExistsById(evidenceId);
    }

    @Override
    public boolean isBackupSourceInUse(UUID organizationId, UUID sourceId) {
        return evidenceRepository.existsByOrganizationIdAndBackupRun_SourceId(organizationId, sourceId);
    }

    /**
     * Builds the responses of these items, in their order, with their controls read
     * in one query.
     */
    private List<ComplianceEvidenceResponse> toResponses(UUID organizationId, List<ComplianceEvidence> evidence) {
        List<ComplianceEvidenceResponse> responses = new ArrayList<>();
        if (evidence.isEmpty()) {
            return responses;
        }
        List<UUID> evidenceIds = new ArrayList<>();
        for (ComplianceEvidence item : evidence) {
            evidenceIds.add(item.getId());
        }

        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        for (ComplianceControlLinkProjection link : evidenceRepository.findControlLinksByEvidenceIds(organizationId,
                evidenceIds)) {
            linkGrouper.addTo(controls, link.getOwnerId(), link);
        }

        for (ComplianceEvidence item : evidence) {
            responses.add(evidenceMapper.toResponse(item, linkGrouper.linksOf(controls, item.getId())));
        }
        return responses;
    }
}
