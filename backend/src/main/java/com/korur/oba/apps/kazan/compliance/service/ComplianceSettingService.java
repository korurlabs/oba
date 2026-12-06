package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service of an organization's compliance settings: the key prefix of new
 * controls and the counter their numbers come from.
 */
public interface ComplianceSettingService {

    /**
     * Hands out the next control number of the organization, from 1, and creates
     * the settings row with the default prefix when the organization has none. Runs
     * only inside the caller's transaction, so the row lock it takes orders
     * concurrent creates and a failed create rolls the number back.
     *
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextControlNumber(UUID organizationId);

    /**
     * Hands out the next risk number of the organization, from 1, as
     * {@link #nextControlNumber} does for controls.
     *
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextRiskNumber(UUID organizationId);

    /**
     * Hands out the next asset number of the organization, from 1, as
     * {@link #nextControlNumber} does for controls.
     *
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextAssetNumber(UUID organizationId);

    /**
     * Hands out the next evidence number of the organization, from 1, as
     * {@link #nextControlNumber} does for controls.
     *
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextEvidenceNumber(UUID organizationId);

    /**
     * Sets the key prefix of new controls, and of new risks, assets and evidence when
     * given. Existing items keep their keys, and the numbering goes on.
     *
     * @param user           the authenticated user, recorded as the last editor
     * @param organizationId the organization of the request
     * @param request        the new prefix
     * @return the saved settings
     */
    ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
                                                      ComplianceSettingUpdateRequest request);
}
