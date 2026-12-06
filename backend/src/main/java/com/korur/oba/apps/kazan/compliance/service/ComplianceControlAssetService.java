package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Replaces the links of an organization's controls to the assets they protect. The
 * organization ADMIN role is checked by the access interceptor.
 */
public interface ComplianceControlAssetService {

    /**
     * Replaces the assets a control of the organization protects. A link holds only
     * the two IDs: links that stay are kept, new ones are added and missing ones are
     * deleted; an empty list unlinks them all. Every asset must belong to the organization. The
     * compliance score is not touched.
     *
     * @param user           the authenticated user, for the log
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the asset IDs
     * @return the control's assets, by asset number
     */
    List<ComplianceAssetSummaryResponse> setControlAssets(User user, UUID organizationId, UUID controlId,
                                                          ComplianceControlAssetsRequest request);
}
