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
 * Implements writes to an organization's compliance settings: the four key counters
 * (controls, risks, assets, evidence) and their prefixes.
 *
 * Each counter is raised only by its atomic upsert (for example
 * {@link ComplianceSettingRepository#incrementAndGetControlKeyCounter}), and the
 * entity maps the counters read-only, so a prefix save never writes back a counter
 * it read before a concurrent create. The control prefix is saved by the atomic upsert
 * of {@link ComplianceSettingRepository#upsertControlKeyPrefix}, so a first prefix save
 * and a first create of an organization cannot both insert its row; the risk, asset
 * and evidence prefixes are optional and, when given, updated on that row afterwards.
 * Each old prefix is read before its write only for the log line. The organization
 * ADMIN role for a prefix change is checked by the access interceptor before these
 * methods run.
 */
@Service
@RequiredArgsConstructor
public class ComplianceSettingServiceImpl implements ComplianceSettingService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceSettingServiceImpl.class);

    private final ComplianceSettingRepository settingRepository;
    private final ComplianceSettingMapper settingMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextControlNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetControlKeyCounter(organizationId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_NUMBER_ISSUED, organizationId, number);

        return number;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextRiskNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetRiskKeyCounter(organizationId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextAssetNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetAssetKeyCounter(organizationId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextEvidenceNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetEvidenceKeyCounter(organizationId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_NUMBER_ISSUED, organizationId, number);
        return number;
    }

    @Override
    @Transactional
    public ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
            ComplianceSettingUpdateRequest request) {
        String oldPrefix = settingRepository.findControlKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_CONTROL_KEY_PREFIX);

        String savedPrefix = settingRepository.upsertControlKeyPrefix(organizationId, request.controlKeyPrefix(),
                user.getId());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                savedPrefix);

        // A null prefix keeps the saved one.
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
