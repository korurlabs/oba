package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service of an organization's asset inventory. The organization ADMIN role is
 * checked by the access interceptor before these methods run.
 */
public interface ComplianceAssetService {

    /**
     * Creates an asset with the next asset number of the organization and the asset
     * key prefix in force. A missing status means ACTIVE; a retired asset needs a
     * retirement reason, an active one has none.
     *
     * @param user           the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request        the fields of the asset
     * @return the created asset
     */
    ComplianceAssetResponse createAsset(User user, UUID organizationId, ComplianceAssetRequest request);

    /**
     * Replaces the fields of an asset of the organization. A missing status keeps the
     * current one; number and key never change.
     *
     * @param user           the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param assetId        the asset
     * @param request        the new fields
     * @return the updated asset
     */
    ComplianceAssetResponse updateAsset(User user, UUID organizationId, UUID assetId, ComplianceAssetRequest request);

    /**
     * Deletes an asset of the organization with its control links. An asset that a
     * risk links to is refused, since a risk needs an asset; it can be retired
     * instead. The number is never handed out again.
     *
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param assetId        the asset
     */
    void deleteAsset(User user, UUID organizationId, UUID assetId);
}
