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
 * Purpose:
 * Replaces the links of an organization's controls to the assets they protect. The organization ADMIN
 * role is checked by the access interceptor.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController}. Kept apart from
 * {@link ComplianceControlService} because asset links never move the compliance score, while every control
 * write may.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceControlAssetService {

    /**
     * Purpose:
     * Replaces the assets a control of the organization protects. A link holds only the two IDs: links
     * that stay are kept, new ones are added and missing ones are deleted; an empty list unlinks them all.
     * Every asset must belong to the organization. The compliance score is not touched. The request names
     * the control version it is based on; another stored version is refused with 409 by
     * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}, and a
     * change of the links bumps the version.
     *
     * Bigger picture:
     * Shows an auditor which assets each control protects. The score counts controls, not assets, so it
     * stays as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, for the log
     * @param organizationId the organization of the request
     * @param controlId the control
     * @param request the asset IDs and the control version they are based on
     * @return the control's assets, by asset number
     */
    List<ComplianceAssetSummaryResponse> setControlAssets(User user, UUID organizationId, UUID controlId,
                                                          ComplianceControlAssetsRequest request);
}
