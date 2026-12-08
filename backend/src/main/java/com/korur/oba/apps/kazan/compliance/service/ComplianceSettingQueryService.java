package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;

/**
 * Purpose:
 * Reads the compliance settings of an organization: the key prefixes of new controls, risks, assets, evidence and
 * policies. An
 * organization that never saved a prefix reads its default, so nobody has to save settings before creating
 * an item.
 *
 * Bigger picture:
 * Called by the settings controller. The prefixes are read from the key sequences of the organization
 * ({@link com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService}), which the creates also read when
 * they build a new key. Reads only. Writes go through {@link ComplianceSettingService}; the
 * implementation is {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
public interface ComplianceSettingQueryService {

    /**
     * Purpose:
     * Returns the compliance settings of the organization.
     *
     * Bigger picture:
     * Feeds the compliance settings screen and the CLI settings command, which show the prefixes before any were
     * saved.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the settings, with the default prefix when the organization has saved none
     */
    ComplianceSettingResponse getComplianceSetting(UUID organizationId);
}
