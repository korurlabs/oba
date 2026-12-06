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
 * Purpose:
 * Read service of an organization's asset inventory.
 *
 * Bigger picture:
 * Called by ComplianceAssetController for the inventory list, and by the asset write service to answer
 * a write with the same shape the list shows. Reads only; the implementation runs in a read-only
 * transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceAssetQueryService {

    /**
     * Purpose:
     * Lists the assets of the organization with their derived criticality, risks and controls. Not paged:
     * an inventory holds tens of assets.
     *
     * Bigger picture:
     * Feeds the asset inventory screen; criticality is derived from confidentiality, integrity and
     * availability, never stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search, key, category and status filters and the sort
     * @return the matching assets
     */
    List<ComplianceAssetResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query);

    /**
     * Purpose:
     * Builds the response of one asset of the organization, with its risks, controls and last editor, for
     * the answer of a write.
     *
     * Bigger picture:
     * Lets a write answer with the same shape as one row of the list, so the client can replace the row
     * without reading the list again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the response
     */
    ComplianceAssetResponse toResponse(UUID organizationId, ComplianceAsset asset);

    /**
     * Purpose:
     * Builds the responses of several assets of the organization, in their order, with their risks and
     * controls, for the answer of a write that changes many assets at once.
     *
     * Bigger picture:
     * Lets a bulk write such as a discovery review answer with rows of the list's shape, and reads the
     * links of all assets in one query each, so the answer costs the same queries as one list page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param assets the assets, in the order of the answer
     * @return one response per asset; empty for no assets
     */
    List<ComplianceAssetResponse> toResponses(UUID organizationId, List<ComplianceAsset> assets);
}
