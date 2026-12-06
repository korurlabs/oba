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
 * Write service of an organization's compliance settings: the key prefix of new
 * controls and the counter their numbers come from.
 *
 * Bigger picture:
 * Every control gets a readable key such as KCTL-23 that people quote in tickets and
 * audits. This service hands out the numbers for {@link ComplianceControlService} and
 * lets an admin change the prefix. Reads go through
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
     * Hands out the next control number of the organization, from 1, and creates
     * the settings row with the default prefix when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the caller's transaction, so the row lock it takes orders
     * concurrent creates and a failed create rolls the number back. Called by
     * {@link ComplianceControlService#createControl}.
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
     * Sets the key prefix of new controls.
     *
     * Bigger picture:
     * Existing controls keep their keys, because people already quote them, and the
     * numbering goes on, so a key is never handed out twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the authenticated user, recorded as the last editor
     * @param organizationId the organization of the request
     * @param request        the new prefix
     * @return the saved settings
     */
    ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
                                                      ComplianceSettingUpdateRequest request);
}
