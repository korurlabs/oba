package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceSettingServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceSettingService}: writes to an organization's compliance settings, the five key counters
 * (controls, risks, assets, evidence, policies) and their prefixes.
 *
 * Bigger picture:
 * Each counter is raised only by its atomic upsert (for example
 * {@link ComplianceSettingRepository#incrementAndGetControlKeyCounter}), and the entity maps the counters read-only, so
 * a prefix save never writes back a counter it read before a concurrent create. The control prefix is saved by the
 * atomic upsert of {@link ComplianceSettingRepository#upsertControlKeyPrefix}, so a first prefix save and a first
 * create of an organization cannot both insert its row; the risk, asset, evidence and policy prefixes are optional
 * and, when given, updated on that row afterwards. Each old prefix is read before its write only for the log line. The
 * organization ADMIN role for a prefix change is checked by the access interceptor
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

    // Raises the counters and saves the prefixes with atomic statements.
    private final ComplianceSettingRepository settingRepository;

    // Builds the settings response from the saved prefixes.
    private final ComplianceSettingMapper settingMapper;

    // Logs each issued number and each prefix change.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Hands out the next control number of the organization, from 1, through the atomic counter upsert, which creates
     * the settings row with the default prefixes when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the control create's transaction ({@link Propagation#MANDATORY}).
     * {@link ComplianceSettingRepository#incrementAndGetControlKeyCounter} holds its row lock until the transaction
     * ends, so concurrent creates get distinct numbers and a failed create rolls its number back. The control create
     * joins the number with the control prefix into the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextControlNumber(UUID organizationId) {
        // Record which organization's control counter a create asks.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_NUMBER_ISSUING, organizationId);
        // Raise the counter in one atomic upsert, whose row lock makes a concurrent create wait for this one.
        int number = settingRepository.incrementAndGetControlKeyCounter(organizationId);
        // Record the number handed out, so a gap in the keys can be traced to a create that rolled back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    /**
     * Purpose:
     * Hands out the next risk number of the organization, from 1, through the atomic counter upsert, which creates
     * the settings row with the default prefixes when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the caller's transaction ({@link Propagation#MANDATORY}), so the row lock of the upsert orders
     * concurrent creates and a failed create rolls the number back. Numbers are never reused, so a key cited in an
     * audit never points at another risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextRiskNumber(UUID organizationId) {
        // Record which organization's risk counter a create asks.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_NUMBER_ISSUING, organizationId);
        // Raise the counter in one atomic upsert, whose row lock makes a concurrent create wait for this one.
        int number = settingRepository.incrementAndGetRiskKeyCounter(organizationId);
        // Record the number handed out, so a gap in the keys can be traced to a create that rolled back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    /**
     * Purpose:
     * Hands out the next asset number of the organization, from 1, through the atomic counter upsert, which creates
     * the settings row with the default prefixes when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the caller's transaction ({@link Propagation#MANDATORY}), so the row lock of the upsert orders
     * concurrent creates and a failed create rolls the number back. The asset create joins it with the asset prefix
     * into the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextAssetNumber(UUID organizationId) {
        // Record which organization's asset counter a create asks.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_NUMBER_ISSUING, organizationId);
        // Raise the counter in one atomic upsert, whose row lock makes a concurrent create wait for this one.
        int number = settingRepository.incrementAndGetAssetKeyCounter(organizationId);
        // Record the number handed out, so a gap in the keys can be traced to a create that rolled back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    /**
     * Purpose:
     * Hands out the next evidence number of the organization, from 1, through the atomic counter upsert, which creates
     * the settings row with the default prefixes when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the caller's transaction ({@link Propagation#MANDATORY}), so the row lock of the upsert orders
     * concurrent creates and a failed create rolls the number back. Numbers are never reused, so a key cited in an
     * audit never points at other evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextEvidenceNumber(UUID organizationId) {
        // Record which organization's evidence counter a create asks.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_NUMBER_ISSUING, organizationId);
        // Raise the counter in one atomic upsert, whose row lock makes a concurrent create wait for this one.
        int number = settingRepository.incrementAndGetEvidenceKeyCounter(organizationId);
        // Record the number handed out, so a gap in the keys can be traced to a create that rolled back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    /**
     * Purpose:
     * Hands out the next policy number of the organization, from 1, through the atomic counter upsert, which creates
     * the settings row with the default prefixes when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the caller's transaction ({@link Propagation#MANDATORY}), so the row lock of the upsert orders
     * concurrent creates and a failed create rolls the number back. Numbers are never reused, so a key cited in an
     * audit never points at another policy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextPolicyNumber(UUID organizationId) {
        // Record which organization's policy counter a create asks.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_NUMBER_ISSUING, organizationId);
        // Raise the counter in one atomic upsert, whose row lock makes a concurrent create wait for this one.
        int number = settingRepository.incrementAndGetPolicyKeyCounter(organizationId);
        // Record the number handed out, so a gap in the keys can be traced to a create that rolled back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    /**
     * Saves the key prefixes of an organization and answers the prefixes now in force.
     *
     * Step 1 - Save the control prefix:
     * The control prefix is required. It is saved by an atomic upsert, so the first prefix save of an organization and
     * its first create cannot both insert the settings row. The old prefix is read first only for the log line.
     *
     * Step 2 - Save the optional prefixes:
     * The risk, asset, evidence and policy prefixes are updated on that row only when the request names them. A null
     * prefix keeps the saved one, so a client that knows only the control prefix stays compatible.
     *
     * Step 3 - Answer the prefixes in force:
     * The four optional prefixes are read back, falling back to their defaults, and returned with the saved control
     * prefix. Existing items keep their keys, and the numbering goes on.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param user the authenticated user, recorded as the last editor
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
        // The control prefix is always sent; its upsert creates the settings row when the organization has none yet.
        String savedControlPrefix = saveControlPrefix(user, organizationId, request.controlKeyPrefix());
        // A risk prefix is optional; without one the saved prefix stays.
        saveRiskPrefixWhenGiven(organizationId, request.riskKeyPrefix());
        // An asset prefix is optional; without one the saved prefix stays.
        saveAssetPrefixWhenGiven(organizationId, request.assetKeyPrefix());
        // An evidence prefix is optional; without one the saved prefix stays.
        saveEvidencePrefixWhenGiven(organizationId, request.evidenceKeyPrefix());
        // A policy prefix is optional; without one the saved prefix stays.
        savePolicyPrefixWhenGiven(organizationId, request.policyKeyPrefix());
        // Read back the prefixes now in force, so the answer shows what the next keys will use.
        ComplianceSetting settingsInForce = findSettingsInForce(organizationId, savedControlPrefix);
        // Answer with the same shape a read of the settings returns.
        ComplianceSettingResponse savedSettings = settingMapper.toResponse(settingsInForce);
        // Record the prefixes now in force.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_UPDATED, organizationId,
                settingsInForce.getControlKeyPrefix(), settingsInForce.getRiskKeyPrefix(),
                settingsInForce.getAssetKeyPrefix(), settingsInForce.getEvidenceKeyPrefix(),
                settingsInForce.getPolicyKeyPrefix());
        return savedSettings;
    }

    /**
     * Purpose:
     * Saves the control key prefix of the organization and logs the change from the old prefix.
     *
     * Bigger picture:
     * The atomic upsert of {@link ComplianceSettingRepository#upsertControlKeyPrefix} creates the
     * settings row when the organization has none, so a first prefix save and a first create cannot
     * both insert it. The old prefix is read before the write only for the log line.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param user the admin who saves, recorded as the last editor
     * @param organizationId the organization of the request
     * @param controlKeyPrefix the new control key prefix
     * @return the saved control key prefix
     */
    private String saveControlPrefix(User user, UUID organizationId, String controlKeyPrefix) {
        String oldPrefix = settingRepository.findControlKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_CONTROL_KEY_PREFIX);
        String savedPrefix = settingRepository.upsertControlKeyPrefix(organizationId, controlKeyPrefix, user.getId());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                savedPrefix);
        return savedPrefix;
    }

    /**
     * Purpose:
     * Saves the risk key prefix of the organization when the request names one, and logs the change.
     *
     * Bigger picture:
     * The prefix is optional in the request, so a client that only edits the control prefix keeps
     * the saved risk prefix. Runs after {@link #saveControlPrefix}, so the settings row exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param riskKeyPrefix the new risk key prefix, or null to keep the saved one
     */
    private void saveRiskPrefixWhenGiven(UUID organizationId, String riskKeyPrefix) {
        // No prefix in the request keeps the saved one, so nothing is written.
        if (riskKeyPrefix == null) {
            return;
        }
        String oldPrefix = settingRepository.findRiskKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_RISK_KEY_PREFIX);
        settingRepository.updateRiskKeyPrefix(organizationId, riskKeyPrefix);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                riskKeyPrefix);
    }

    /**
     * Purpose:
     * Saves the asset key prefix of the organization when the request names one, and logs the change.
     *
     * Bigger picture:
     * The prefix is optional in the request, so a client that only edits the control prefix keeps
     * the saved asset prefix. Runs after {@link #saveControlPrefix}, so the settings row exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assetKeyPrefix the new asset key prefix, or null to keep the saved one
     */
    private void saveAssetPrefixWhenGiven(UUID organizationId, String assetKeyPrefix) {
        // No prefix in the request keeps the saved one, so nothing is written.
        if (assetKeyPrefix == null) {
            return;
        }
        String oldPrefix = settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX);
        settingRepository.updateAssetKeyPrefix(organizationId, assetKeyPrefix);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                assetKeyPrefix);
    }

    /**
     * Purpose:
     * Saves the evidence key prefix of the organization when the request names one, and logs the change.
     *
     * Bigger picture:
     * The prefix is optional in the request, so a client that only edits the control prefix keeps
     * the saved evidence prefix. Runs after {@link #saveControlPrefix}, so the settings row exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param evidenceKeyPrefix the new evidence key prefix, or null to keep the saved one
     */
    private void saveEvidencePrefixWhenGiven(UUID organizationId, String evidenceKeyPrefix) {
        // No prefix in the request keeps the saved one, so nothing is written.
        if (evidenceKeyPrefix == null) {
            return;
        }
        String oldPrefix = settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_EVIDENCE_KEY_PREFIX);
        settingRepository.updateEvidenceKeyPrefix(organizationId, evidenceKeyPrefix);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                evidenceKeyPrefix);
    }

    /**
     * Purpose:
     * Saves the policy key prefix of the organization when the request names one, and logs the change.
     *
     * Bigger picture:
     * The prefix is optional in the request, so a client that only edits the control prefix keeps
     * the saved policy prefix. Runs after {@link #saveControlPrefix}, so the settings row exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param policyKeyPrefix the new policy key prefix, or null to keep the saved one
     */
    private void savePolicyPrefixWhenGiven(UUID organizationId, String policyKeyPrefix) {
        // No prefix in the request keeps the saved one, so nothing is written.
        if (policyKeyPrefix == null) {
            return;
        }
        String oldPrefix = settingRepository.findPolicyKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_POLICY_KEY_PREFIX);
        settingRepository.updatePolicyKeyPrefix(organizationId, policyKeyPrefix);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                policyKeyPrefix);
    }

    /**
     * Purpose:
     * Reads the risk, asset, evidence and policy prefixes now in force and puts them together with the
     * control prefix just saved.
     *
     * Bigger picture:
     * A prefix never saved reads as its default, so the answer always shows the prefix the next
     * key will use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param savedControlPrefix the control prefix just saved
     * @return the settings in force, not attached to the persistence context
     */
    private ComplianceSetting findSettingsInForce(UUID organizationId, String savedControlPrefix) {
        String riskPrefix = settingRepository.findRiskKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_RISK_KEY_PREFIX);
        String assetPrefix = settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX);
        String evidencePrefix = settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_EVIDENCE_KEY_PREFIX);
        String policyPrefix = settingRepository.findPolicyKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_POLICY_KEY_PREFIX);
        return ComplianceSetting.builder()
                .organizationId(organizationId)
                .controlKeyPrefix(savedControlPrefix)
                .riskKeyPrefix(riskPrefix)
                .assetKeyPrefix(assetPrefix)
                .evidenceKeyPrefix(evidencePrefix)
                .policyKeyPrefix(policyPrefix)
                .build();
    }
}
