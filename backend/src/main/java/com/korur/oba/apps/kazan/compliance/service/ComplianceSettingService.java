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
 * Purpose:
 * Writes the compliance settings of an organization: the key prefixes of new controls, risks, assets and evidence, and
 * the counters their numbers come from.
 *
 * Bigger picture:
 * Keys such as KRSK-7 are what people quote in tickets and audit records, so numbers come from one counter per
 * organization and kind and are never reused, and a prefix change leaves existing keys alone. Reads go through
 * {@link ComplianceSettingQueryService}; the implementation is
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public interface ComplianceSettingService {

    /**
     * Purpose:
     * Hands out the next control number of the organization, from 1, and creates the settings row with the default
     * prefix when the organization has none. Runs only inside the caller's transaction, so the row lock it takes orders
     * concurrent creates and a failed create rolls the number back.
     *
     * Bigger picture:
     * Called by {@link ComplianceControlService#createControl} inside its transaction, so the key it builds is unique
     * per organization even under concurrent creates.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextControlNumber(UUID organizationId);

    /**
     * Purpose:
     * Hands out the next risk number of the organization, from 1, as {@link #nextControlNumber} does for controls.
     *
     * Bigger picture:
     * Called by the risk create inside its transaction. A deleted risk keeps its number, so a key cited in an audit
     * never points at another risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextRiskNumber(UUID organizationId);

    /**
     * Purpose:
     * Hands out the next asset number of the organization, from 1, as {@link #nextControlNumber} does for controls.
     *
     * Bigger picture:
     * Called by the asset create inside its transaction, so the key it builds is unique per organization even under
     * concurrent creates.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextAssetNumber(UUID organizationId);

    /**
     * Purpose:
     * Hands out the next evidence number of the organization, from 1, as {@link #nextControlNumber} does for controls.
     *
     * Bigger picture:
     * Called by the evidence create inside its transaction. A deleted item keeps its number, so a key cited in an audit
     * never points at other evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextEvidenceNumber(UUID organizationId);

    /**
     * Purpose:
     * Hands out the next playbook number of the organization, from 1, as {@link #nextControlNumber} does for controls.
     *
     * Bigger picture:
     * Called by the playbook create inside its transaction. A deleted playbook keeps its number, so a key cited in a
     * drill run or an audit never points at another playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextPlaybookNumber(UUID organizationId);

    /**
     * Purpose:
     * Hands out the next drill number of the organization, from 1, as {@link #nextControlNumber} does for controls.
     *
     * Bigger picture:
     * Called by the drill create inside its transaction. A deleted drill keeps its number, so a key cited in a run,
     * an evidence item or an audit never points at another drill.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the new number
     */
    int nextDrillNumber(UUID organizationId);

    /**
     * Purpose:
     * Sets the key prefix of new controls, and of new risks, assets and evidence when given. Existing items keep their
     * keys, and the numbering goes on.
     *
     * Bigger picture:
     * Backs the compliance settings screen. A null prefix keeps the saved one, so a client that knows only the control
     * prefix stays compatible.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as the last editor
     * @param organizationId the organization of the request
     * @param request the new prefixes
     * @return the saved settings
     */
    ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
                                                      ComplianceSettingUpdateRequest request);
}
