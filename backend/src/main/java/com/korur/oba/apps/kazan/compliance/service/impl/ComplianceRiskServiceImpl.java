package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements writes to an organization's risk register.
 *
 * A create checks the request and the assets first, then takes the next number from
 * the organization's risk counter, whose upsert holds the settings row lock until
 * the transaction ends, and reads the prefix after that lock. Number and key are set
 * before the risk is first flushed; a create that fails rolls its number back. The
 * database generates the score on every write and Hibernate reads it back, so the
 * answer carries the new score and level.
 *
 * The organization ADMIN role is checked once per request by the access
 * interceptor, and a risk or asset of another organization reads as missing.
 */
@Service
@RequiredArgsConstructor
public class ComplianceRiskServiceImpl implements ComplianceRiskService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskServiceImpl.class);

    private final ComplianceRiskRepository riskRepository;
    private final ComplianceRiskMapper riskMapper;
    private final ComplianceRiskValidator riskValidator;
    private final ComplianceAssetValidator assetValidator;
    private final ComplianceRiskQueryService riskQueryService;
    private final ComplianceSettingService settingService;
    private final ComplianceSettingQueryService settingQueryService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ComplianceRiskResponse createRisk(User user, UUID organizationId, ComplianceRiskRequest request) {
        ComplianceRisk risk = riskMapper.toEntity(request);
        validateAssessment(risk);
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, request.assetIds());

        int number = settingService.nextRiskNumber(organizationId);
        String prefix = settingQueryService.getRiskKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceRiskConstant.KEY_FORMAT, prefix, number);

        risk.setOrganizationId(organizationId);
        risk.setNumber(number);
        risk.setKey(key);
        risk.getAssets().addAll(assets);
        risk.setCreatedBy(user);
        risk.setUpdatedBy(user);
        risk = riskRepository.saveAndFlush(risk);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_CREATED, risk.getId(), organizationId, key,
                risk.getScore(), assets.size());

        return riskQueryService.toResponse(organizationId, risk);
    }

    @Override
    @Transactional
    public ComplianceRiskResponse updateRisk(User user, UUID organizationId, UUID riskId,
                                             ComplianceRiskRequest request) {
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        riskMapper.updateEntity(risk, request);
        validateAssessment(risk);
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, request.assetIds());

        risk.getAssets().clear();
        risk.getAssets().addAll(assets);
        risk.setUpdatedBy(user);
        risk = riskRepository.saveAndFlush(risk);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_UPDATED, riskId, organizationId, risk.getScore(),
                assets.size());

        return riskQueryService.toResponse(organizationId, risk);
    }

    @Override
    @Transactional
    public void deleteRisk(User user, UUID organizationId, UUID riskId) {
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);

        // Hibernate deletes the rows of the three join tables the risk owns.
        riskRepository.delete(risk);
        riskRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_DELETED, riskId, organizationId);
    }

    /**
     * Checks the approval and the acceptance of a risk whose fields the request has
     * just set.
     */
    private void validateAssessment(ComplianceRisk risk) {
        riskValidator.validateApproval(risk.getApproval(), risk.getApprovedOn(), risk.getApprovedBy());
        riskValidator.validateAcceptance(risk.getTreatment(), risk.getAcceptanceJustification());
    }
}
