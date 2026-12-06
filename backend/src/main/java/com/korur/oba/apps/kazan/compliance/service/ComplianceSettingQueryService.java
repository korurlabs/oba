package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;

/**
 * Purpose:
 * Read service of an organization's compliance settings.
 *
 * Bigger picture:
 * The settings hold the key prefix of new controls (KCTL by default). An organization
 * without a settings row reads as the default control key prefix, so nobody has to
 * save settings before creating a control. Writes go through
 * {@link ComplianceSettingService}; the implementation is
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public interface ComplianceSettingQueryService {

    /**
     * Purpose:
     * Returns the compliance settings of the organization.
     *
     * Bigger picture:
     * Feeds the compliance settings screen and the CLI settings command.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the settings, with the default prefix when the organization has saved none
     */
    ComplianceSettingResponse getComplianceSetting(UUID organizationId);

    /**
     * Purpose:
     * Returns the key prefix in force for new controls of the organization.
     *
     * Bigger picture:
     * Read by {@link ComplianceControlService#createControl} to build the key of a new
     * control, such as KCTL-23.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getControlKeyPrefix(UUID organizationId);
}
