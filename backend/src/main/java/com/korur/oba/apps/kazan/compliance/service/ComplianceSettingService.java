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
 * Writes the compliance settings of an organization: the key prefixes of new controls, risks, assets, evidence and
 * policies.
 *
 * Bigger picture:
 * Keys such as KRSK-7 are what people quote in tickets and audit records. The prefixes and the numbers live in the key
 * sequences of the organization ({@link com.korur.oba.apps.kazan.keysequence.service.KeySequenceService}), so a prefix
 * change leaves existing keys alone and the numbering goes on. Reads go through
 * {@link ComplianceSettingQueryService}; the implementation is
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
public interface ComplianceSettingService {

    /**
     * Purpose:
     * Sets the key prefix of new controls, and of new risks, assets, evidence and policies when given. Existing items
     * keep their keys, and the numbering goes on.
     *
     * Bigger picture:
     * Backs the compliance settings screen. A null prefix keeps the saved one, so a client that knows only the control
     * prefix stays compatible.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param user the authenticated user, recorded as the last editor
     * @param organizationId the organization of the request
     * @param request the new prefixes
     * @return the saved settings
     */
    ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
                                                      ComplianceSettingUpdateRequest request);
}
