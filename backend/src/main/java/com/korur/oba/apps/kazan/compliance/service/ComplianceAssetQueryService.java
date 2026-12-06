package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;

/**
 * Read service of an organization's asset inventory.
 */
public interface ComplianceAssetQueryService {

    /**
     * Lists the assets of the organization with their derived criticality, risks and
     * controls. Not paged: an inventory holds tens of assets.
     *
     * @param organizationId the organization of the request
     * @param query          the optional search, key, category and status filters and the sort
     * @return the matching assets
     */
    List<ComplianceAssetResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query);

    /**
     * Builds the response of one asset of the organization, with its risks, controls
     * and last editor, for the answer of a write.
     *
     * @param organizationId the organization of the request
     * @param asset          the asset
     * @return the response
     */
    ComplianceAssetResponse toResponse(UUID organizationId, ComplianceAsset asset);
}
