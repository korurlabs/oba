package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;

/**
 * Read service of an organization's compliance settings. An organization without
 * a settings row reads as the default control key prefix.
 */
public interface ComplianceSettingQueryService {

    /**
     * Returns the compliance settings of the organization.
     *
     * @param organizationId the organization of the request
     * @return the settings, with the default prefix when the organization has saved none
     */
    ComplianceSettingResponse getComplianceSetting(UUID organizationId);

    /**
     * Returns the key prefix in force for new controls of the organization.
     *
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getControlKeyPrefix(UUID organizationId);

    /**
     * Returns the key prefix in force for new risks of the organization.
     *
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getRiskKeyPrefix(UUID organizationId);

    /**
     * Returns the key prefix in force for new assets of the organization.
     *
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getAssetKeyPrefix(UUID organizationId);

    /**
     * Returns the key prefix in force for new evidence of the organization.
     *
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getEvidenceKeyPrefix(UUID organizationId);
}
