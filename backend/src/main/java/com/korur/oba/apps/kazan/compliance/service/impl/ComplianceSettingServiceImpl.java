package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceSettingServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceSettingService}: saves the key prefixes of an organization's controls, risks, assets,
 * evidence and policies.
 *
 * Bigger picture:
 * The prefixes live in the key sequences of the organization, one per kind, next to the counter the creates raise, so
 * every prefix is saved through {@link KeySequenceService#setPrefix}, which leaves the counter alone and logs the
 * change with the old prefix. The organization ADMIN role for a prefix change is checked by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}) before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class ComplianceSettingServiceImpl implements ComplianceSettingService {

    // Prefix that tags every log line of this service.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceSettingServiceImpl.class);

    // Saves the prefix of each key kind.
    private final KeySequenceService keySequenceService;

    // Reads back the prefixes in force for the answer.
    private final KeySequenceQueryService keySequenceQueryService;

    // Builds the settings response from the prefixes in force.
    private final ComplianceSettingMapper settingMapper;

    // Logs each settings change.
    private final LoggingService loggingService;

    /**
     * Saves the key prefixes of an organization and answers the prefixes now in force.
     *
     * Step 1 - Save the control prefix:
     * The control prefix is required and always saved. The key sequence creates the control row when the organization
     * has none yet.
     *
     * Step 2 - Save the optional prefixes:
     * The risk, asset, evidence and policy prefixes are saved only when the request names them. A null prefix keeps
     * the saved one, so a client that knows only the control prefix stays compatible.
     *
     * Step 3 - Answer the prefixes in force:
     * The five prefixes are read back, a never saved one as its default, so the answer shows what the next keys will
     * use. Existing items keep their keys, and the numbering goes on.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param user the authenticated user, recorded in the prefix change log
     * @param organizationId the organization of the request
     * @param request the new prefixes; the risk, asset, evidence and policy prefixes may be null
     * @return the saved settings
     */
    @Override
    @Transactional
    public ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
            ComplianceSettingUpdateRequest request) {
        // Record who changes the key prefixes and where.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_UPDATING, user.getId(), organizationId);
        // The control prefix is always sent, so it is always saved.
        keySequenceService.setPrefix(user, organizationId, KeySequenceKind.CONTROL, request.controlKeyPrefix());
        // A risk prefix is optional; without one the saved prefix stays.
        savePrefixWhenGiven(user, organizationId, KeySequenceKind.RISK, request.riskKeyPrefix());
        // An asset prefix is optional; without one the saved prefix stays.
        savePrefixWhenGiven(user, organizationId, KeySequenceKind.ASSET, request.assetKeyPrefix());
        // An evidence prefix is optional; without one the saved prefix stays.
        savePrefixWhenGiven(user, organizationId, KeySequenceKind.EVIDENCE, request.evidenceKeyPrefix());
        // A policy prefix is optional; without one the saved prefix stays.
        savePrefixWhenGiven(user, organizationId, KeySequenceKind.POLICY, request.policyKeyPrefix());
        // Read back the prefixes now in force, so the answer shows what the next keys will use.
        String controlPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.CONTROL);
        String riskPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RISK);
        String assetPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.ASSET);
        String evidencePrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE);
        String policyPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.POLICY);
        // Answer with the same shape a read of the settings returns.
        ComplianceSettingResponse savedSettings = settingMapper.toResponse(controlPrefix, riskPrefix, assetPrefix,
                evidencePrefix, policyPrefix);
        // Record the prefixes now in force.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_UPDATED, organizationId, controlPrefix, riskPrefix,
                assetPrefix, evidencePrefix, policyPrefix);
        return savedSettings;
    }

    /**
     * Purpose:
     * Saves the key prefix of one kind when the request names one.
     *
     * Bigger picture:
     * The risk, asset, evidence and policy prefixes are optional in the request, so a client that only edits the
     * control prefix keeps the saved ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-08
     * @param user the admin who saves, recorded in the prefix change log
     * @param organizationId the organization of the request
     * @param kind the key kind whose prefix changes
     * @param prefix the new prefix, or null to keep the saved one
     */
    private void savePrefixWhenGiven(User user, UUID organizationId, KeySequenceKind kind, String prefix) {
        // No prefix in the request keeps the saved one, so nothing is written.
        if (prefix == null) {
            return;
        }
        keySequenceService.setPrefix(user, organizationId, kind, prefix);
    }
}
