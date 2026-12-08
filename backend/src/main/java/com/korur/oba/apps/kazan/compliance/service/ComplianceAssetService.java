package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of an organization's asset inventory. The organization ADMIN role is checked by the
 * access interceptor before these methods run.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceAssetController} for create, update
 * and delete. The asset inventory is what risks are scenarios on and what controls protect, so its rules keep a
 * risk from losing its last asset. Answers go through {@link ComplianceAssetQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceAssetService {

    /**
     * Purpose:
     * Creates an asset with the next asset number of the organization and the asset key prefix in force. A
     * missing status means ACTIVE; a retired asset needs a retirement reason, an active one has none.
     *
     * Bigger picture:
     * The number and key come from the organization's compliance setting counter, so a key is never handed
     * out twice, even after a delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields of the asset
     * @return the created asset
     */
    ComplianceAssetDetailResponse createAsset(User user, UUID organizationId, ComplianceAssetCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of an asset of the organization. A missing status keeps the current one; number
     * and key never change.
     *
     * Bigger picture:
     * Number and key identify the asset in audit records, so an edit keeps them. The request names the
     * version the client read, and the edit is refused with 409 and the stored version when the asset
     * changed since, so two admins cannot overwrite each other unseen; a status change is part of this
     * edit and checked the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param assetId the asset
     * @param request the new fields and the version they are based on
     * @return the updated asset with its new version
     */
    ComplianceAssetDetailResponse updateAsset(User user, UUID organizationId, UUID assetId,
                                        ComplianceAssetUpdateRequest request);

    /**
     * Purpose:
     * Deletes an asset of the organization with its control links. An asset that a risk links to is
     * refused, since a risk needs an asset; it can be retired instead. The number is never handed out
     * again.
     *
     * Bigger picture:
     * A risk is a scenario on at least one asset, so deleting the last asset of a risk would leave a risk
     * on nothing; retiring keeps the history instead.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param assetId the asset
     */
    void deleteAsset(User user, UUID organizationId, UUID assetId);
}
