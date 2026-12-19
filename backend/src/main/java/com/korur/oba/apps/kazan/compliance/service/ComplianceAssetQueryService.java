package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSupplierResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;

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
 * @updated 2026-12-19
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
     * Lists every Otak supplier of the organization that an asset may name, by name with case ignored and then
     * by id.
     *
     * Bigger picture:
     * Feeds the supplier picker of the asset form. It is read through Kazan, not Otak, so an admin without Otak
     * access still picks a supplier; the list holds exactly the relations the write check accepts. Unpaged, since
     * an organization holds tens of suppliers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization of the request
     * @return the suppliers in name order; empty when Otak holds none
     */
    List<ComplianceAssetSupplierResponse> listSupplierCandidates(UUID organizationId);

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

    /**
     * Purpose:
     * Reads the summaries of these assets of the organization, with the criticality of the moment, keyed by asset
     * ID.
     *
     * Bigger picture:
     * Lets a domain that links to assets, such as vulnerabilities, show each linked asset without reading the
     * compliance tables itself, and with one query for a whole page. Criticality stays derived here, in the
     * compliance domain. An ID of another organization, or of no asset, has no entry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds the asset IDs, possibly empty
     * @return the summary of each asset found, by asset ID, in asset number order
     */
    Map<UUID, ComplianceAssetSummaryResponse> getAssetSummariesByIds(UUID organizationId,
                                                                    Collection<UUID> assetIds);

    /**
     * Purpose:
     * Finds the assets among these IDs that another domain may link: assets of the organization that are in the
     * inventory and active, by number.
     *
     * Bigger picture:
     * A vulnerability may expose only an asset an auditor can find in the inventory, so a find waiting for
     * review, a part of another asset, an ignored find and a retired asset are left out, as are assets of other
     * organizations. The caller compares the result with what it asked for and refuses the rest.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds the asset IDs, possibly empty
     * @return the linkable assets, by number
     */
    List<ComplianceAsset> getLinkableEntitiesByIds(UUID organizationId, Collection<UUID> assetIds);

    /**
     * Purpose:
     * Reads several assets of the organization by ID.
     *
     * Bigger picture:
     * Lets another domain read the provider fields of the assets it points to, such as the Azure id a backup
     * source is read by. An ID of another organization or of no asset is absent from the map.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds       the asset IDs
     * @return the assets by ID; empty for no IDs
     */
    Map<UUID, ComplianceAsset> getEntitiesByIds(UUID organizationId, Collection<UUID> assetIds);

    /**
     * Purpose:
     * Reads the assets of the organization that a provider knows by these ids, among the given types.
     *
     * Bigger picture:
     * Lets the backup domain find the asset of an Azure resource it is asked to follow. Azure ids are stored lower
     * case, so the caller passes them lower case. Every status and review state is returned; the caller decides
     * which it accepts.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @param externalIds    the provider ids, lower case for Azure
     * @param resourceTypes  the types to keep
     * @return the assets by external id; empty for no ids or no types
     */
    Map<String, ComplianceAsset> getEntitiesByExternalIds(UUID organizationId, Collection<String> externalIds,
                                                          Collection<ComplianceAssetResourceType> resourceTypes);

    /**
     * Purpose:
     * Lists the IDs of the organization's assets whose provider resource name contains the search, case ignored.
     *
     * Bigger picture:
     * Lets the backup source search find a source by the resource name of its asset. The wildcards of the search
     * are escaped, so a search for "100%" matches only that text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param search         the search text, not blank
     * @return the matching asset IDs, possibly none
     */
    List<UUID> getIdsByResourceNameSearch(UUID organizationId, String search);
}
