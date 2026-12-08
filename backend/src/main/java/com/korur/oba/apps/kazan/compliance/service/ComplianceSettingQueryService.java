package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;

/**
 * Purpose:
 * Reads the compliance settings of an organization: the key prefixes of new controls, risks, assets and evidence. An
 * organization without a settings row reads as the default prefixes, so nobody has to save settings before creating
 * an item.
 *
 * Bigger picture:
 * Called by the settings controller and by the create services of controls, risks, assets and evidence, which build
 * each new key from the prefix in force. Reads only. Writes go through {@link ComplianceSettingService}; the
 * implementation is {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl}.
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

    /**
     * Purpose:
     * Returns the key prefix in force for new controls of the organization.
     *
     * Bigger picture:
     * Read by {@link ComplianceControlService#createControl}, which joins the prefix and the next number into the
     * key of a new control, such as KCTL-23.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getControlKeyPrefix(UUID organizationId);

    /**
     * Purpose:
     * Returns the key prefix in force for new risks of the organization.
     *
     * Bigger picture:
     * Read by the risk create, which joins the prefix and the next number into the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getRiskKeyPrefix(UUID organizationId);

    /**
     * Purpose:
     * Returns the key prefix in force for new assets of the organization.
     *
     * Bigger picture:
     * Read by the asset create, which joins the prefix and the next number into the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getAssetKeyPrefix(UUID organizationId);

    /**
     * Purpose:
     * Returns the key prefix in force for new evidence of the organization.
     *
     * Bigger picture:
     * Read by the evidence create, which joins the prefix and the next number into the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getEvidenceKeyPrefix(UUID organizationId);

    /**
     * Purpose:
     * Returns the key prefix in force for new playbooks of the organization.
     *
     * Bigger picture:
     * Read by the playbook create, which joins the prefix and the next number into the key inside the same
     * transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getPlaybookKeyPrefix(UUID organizationId);

    /**
     * Purpose:
     * Returns the key prefix in force for new drills of the organization.
     *
     * Bigger picture:
     * Read by the drill create, which joins the prefix and the next number into the key inside the same
     * transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    String getDrillKeyPrefix(UUID organizationId);
}
