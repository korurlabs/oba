package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;

/**
 * Purpose:
 * Read service of an organization's asset inventory.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceAssetController} for the inventory
 * list and the single read, and by {@link ComplianceAssetService} to answer a write with
 * the {@link com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse} an edit screen needs.
 * Reads only; the implementation runs in a read-only transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceAssetQueryService {

    /**
     * Purpose:
     * Lists one page of the organization's assets with their derived criticality, risks and controls.
     *
     * Bigger picture:
     * Feeds the asset inventory screen, which a discovery sync can fill with hundreds of assets, so it is
     * paged; criticality is derived from confidentiality, integrity and availability, never stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query the page, the optional search, key, category and status filters and the sort
     * @return the page of matching assets, with the total that matched
     */
    Page<ComplianceAssetListResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query);

    /**
     * Purpose:
     * Builds the detail response of one asset of the organization, with its risks, controls and last editor, for
     * the answer of a write.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs: the fields of a list row plus
     * its version, so the client can send its next update without reading the asset again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the detail response
     */
    ComplianceAssetDetailResponse toDetailResponse(UUID organizationId, ComplianceAsset asset);

    /**
     * Purpose:
     * Builds the list rows of several assets of the organization, in their order, with their risks,
     * controls, editors and parents, for the answer of a write that changes many assets at once.
     *
     * Bigger picture:
     * Lets a bulk write such as a discovery review answer with rows of the list's shape, and reads the
     * links of all assets in one query each, so the answer costs the same queries as one list page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assets the assets, in the order of the answer
     * @return one row per asset; empty for no assets
     */
    List<ComplianceAssetListResponse> toListResponses(UUID organizationId, List<ComplianceAsset> assets);

    /**
     * Purpose:
     * Reads one asset of the organization with its criticality, risks, controls and
     * version.
     *
     * Bigger picture:
     * Feeds the edit screen of an asset, which sends the version of the
     * {@link ComplianceAssetDetailResponse} back with its update. An asset of another
     * organization reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param assetId        the asset
     * @return the asset's detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no asset with the ID
     */
    ComplianceAssetDetailResponse getAsset(UUID organizationId, UUID assetId);
}
