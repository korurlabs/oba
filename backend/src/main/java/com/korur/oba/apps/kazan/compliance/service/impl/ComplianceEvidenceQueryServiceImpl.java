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
 * Purpose:
 * Implements {@link ComplianceEvidenceQueryService}: the reads of an organization's
 * evidence.
 *
 * Bigger picture:
 * A list reads the controls of all listed items in one query, so the number of
 * queries does not grow with the number of items; the source, the collector and the
 * last editor come with the evidence row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceEvidenceQueryServiceImpl implements ComplianceEvidenceQueryService {

    // Reads the organization's evidence and its control links.
    private final ComplianceEvidenceRepository evidenceRepository;

    // Builds the evidence responses with their flat source and user fields.
    private final ComplianceEvidenceMapper evidenceMapper;

    // Looks up evidence by ID for the attachment checks of shrine.
    private final ComplianceEvidenceValidator evidenceValidator;

    // Groups the control link rows by evidence, keeping the order of the query.
    private final ComplianceLinkGrouper linkGrouper;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    /**
     * Purpose:
     * Lists the organization's evidence that matches the filters, in the requested
     * order, with the controls each item proves.
     *
     * Bigger picture:
     * Feeds the evidence register. Not paged, since an organization holds tens to a
     * few hundred items; the control links are read in one query for the whole list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search, key, type and control filters and the sort
     * @return the matching evidence
     */
    @Override
    public List<ComplianceEvidenceResponse> listEvidence(UUID organizationId, ComplianceEvidenceQueryRequest query) {
        List<ComplianceEvidence> evidence = evidenceRepository.findAll(
                ComplianceEvidenceSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toResponses(organizationId, evidence);
    }

    /**
     * Purpose:
     * Builds the response of one evidence item of the organization, with its controls.
     *
     * Bigger picture:
     * Lets a write answer with the same shape as one row of the list, so the client
     * can replace the row without reading the list again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param evidence the evidence item
     * @return the response
     */
    @Override
    public ComplianceEvidenceResponse toResponse(UUID organizationId, ComplianceEvidence evidence) {
        return toResponses(organizationId, List.of(evidence)).get(0);
    }

    /**
     * Purpose:
     * Reads an evidence item by ID, whatever its organization.
     *
     * Bigger picture:
     * Used by shrine's attachment checks, which compare the item's organization with
     * the caller's themselves, so files of a FILE item stay inside its organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidenceId the evidence item
     * @return the evidence item
     */
    @Override
    public ComplianceEvidence getEntityById(UUID evidenceId) {
        return evidenceValidator.ensureEvidenceExistsById(evidenceId);
    }

    /**
     * Purpose:
     * Tells whether any evidence of the organization points at a run of this backup
     * source.
     *
     * Bigger picture:
     * Lets the backup domain refuse to delete a source whose runs prove controls, so
     * evidence never loses its source without notice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId the backup source
     * @return true when evidence uses a run of the source
     */
    @Override
    public boolean isBackupSourceInUse(UUID organizationId, UUID sourceId) {
        return evidenceRepository.existsByOrganizationIdAndBackupRun_SourceId(organizationId, sourceId);
    }

    /**
     * Builds the responses of these items, in their order, with their controls.
     *
     * Step 1 - Collect the evidence IDs:
     * An empty list answers at once, so no link query runs for nothing. Otherwise the
     * IDs of all items are collected for the link query.
     *
     * Step 2 - Read and group the control links:
     * The control links of all items are read in one query and grouped by item.
     *
     * Step 3 - Build one response per item:
     * Each item gets its controls, an empty list when it proves none, in the order of
     * the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param evidence the evidence items, in the order of the answer
     * @return one response per item
     */
    private List<ComplianceEvidenceResponse> toResponses(UUID organizationId, List<ComplianceEvidence> evidence) {
        // 1. Collect the evidence IDs
        List<ComplianceEvidenceResponse> responses = new ArrayList<>();
        if (evidence.isEmpty()) {
            return responses;
        }
        List<UUID> evidenceIds = new ArrayList<>();
        for (ComplianceEvidence item : evidence) {
            evidenceIds.add(item.getId());
        }

        // 2. Read and group the control links
        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        for (ComplianceControlLinkProjection link : evidenceRepository.findControlLinksByEvidenceIds(organizationId,
                evidenceIds)) {
            linkGrouper.addTo(controls, link.getOwnerId(), link);
        }

        // 3. Build one response per item
        for (ComplianceEvidence item : evidence) {
            responses.add(evidenceMapper.toResponse(item, linkGrouper.linksOf(controls, item.getId())));
        }
        return responses;
    }
}
