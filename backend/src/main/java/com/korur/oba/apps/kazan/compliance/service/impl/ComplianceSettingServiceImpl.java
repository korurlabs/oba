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
 * Implements {@link ComplianceSettingService}: writes to an organization's compliance settings, the four key counters
 * (controls, risks, assets, evidence) and their prefixes.
 *
 * Bigger picture:
 * Each counter is raised only by its atomic upsert (for example
 * {@link ComplianceSettingRepository#incrementAndGetControlKeyCounter}), and the entity maps the counters read-only, so
 * a prefix save never writes back a counter it read before a concurrent create. The control prefix is saved by the
 * atomic upsert of {@link ComplianceSettingRepository#upsertControlKeyPrefix}, so a first prefix save and a first
 * create of an organization cannot both insert its row; the risk, asset and evidence prefixes are optional and, when
 * given, updated on that row afterwards. Each old prefix is read before its write only for the log line. The
 * organization ADMIN role for a prefix change is checked by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}) before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextControlNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetControlKeyCounter(organizationId);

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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextRiskNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetRiskKeyCounter(organizationId);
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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextAssetNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetAssetKeyCounter(organizationId);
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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextEvidenceNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetEvidenceKeyCounter(organizationId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_NUMBER_ISSUED, organizationId, number);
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
     * The risk, asset and evidence prefixes are updated on that row only when the request names them. A null prefix
     * keeps the saved one, so a client that knows only the control prefix stays compatible.
     *
     * Step 3 - Answer the prefixes in force:
     * The three optional prefixes are read back, falling back to their defaults, and returned with the saved control
     * prefix. Existing items keep their keys, and the numbering goes on.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as the last editor
     * @param organizationId the organization of the request
     * @param request the new prefixes; the risk, asset and evidence prefixes may be null
     * @return the saved settings
     */
    @Override
    @Transactional
    public ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
            ComplianceSettingUpdateRequest request) {
        // 1. Save the control prefix
        String oldPrefix = settingRepository.findControlKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_CONTROL_KEY_PREFIX);

        String savedPrefix = settingRepository.upsertControlKeyPrefix(organizationId, request.controlKeyPrefix(),
                user.getId());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                savedPrefix);

        // 2. Save the optional prefixes; a null prefix keeps the saved one
        if (request.riskKeyPrefix() != null) {
            String oldRiskPrefix = settingRepository.findRiskKeyPrefixByOrganizationId(organizationId)
                    .orElse(ComplianceSettingConstant.DEFAULT_RISK_KEY_PREFIX);
            settingRepository.updateRiskKeyPrefix(organizationId, request.riskKeyPrefix());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_KEY_PREFIX_CHANGED, organizationId,
                    oldRiskPrefix, request.riskKeyPrefix());
        }
        if (request.assetKeyPrefix() != null) {
            String oldAssetPrefix = settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)
                    .orElse(ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX);
            settingRepository.updateAssetKeyPrefix(organizationId, request.assetKeyPrefix());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_PREFIX_CHANGED, organizationId,
                    oldAssetPrefix, request.assetKeyPrefix());
        }
        if (request.evidenceKeyPrefix() != null) {
            String oldEvidencePrefix = settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId)
                    .orElse(ComplianceSettingConstant.DEFAULT_EVIDENCE_KEY_PREFIX);
            settingRepository.updateEvidenceKeyPrefix(organizationId, request.evidenceKeyPrefix());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_KEY_PREFIX_CHANGED, organizationId,
                    oldEvidencePrefix, request.evidenceKeyPrefix());
        }

        // 3. Answer the prefixes in force
        String riskPrefix = settingRepository.findRiskKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_RISK_KEY_PREFIX);
        String assetPrefix = settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX);
        String evidencePrefix = settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_EVIDENCE_KEY_PREFIX);

        ComplianceSetting setting = ComplianceSetting.builder()
                .organizationId(organizationId)
                .controlKeyPrefix(savedPrefix)
                .riskKeyPrefix(riskPrefix)
                .assetKeyPrefix(assetPrefix)
                .evidenceKeyPrefix(evidencePrefix)
                .build();

        return settingMapper.toResponse(setting);
    }
}
