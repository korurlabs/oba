package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlAssetServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlAssetService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the replacement of the assets a control protects. Only the join table
 * changes, never a column of the control, so the write needs no scoring lock and the
 * compliance score stays as it is.
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlAssetServiceImpl implements ComplianceControlAssetService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlAssetServiceImpl.class);

    private final ComplianceControlRepository controlRepository;
    private final ComplianceControlValidator controlValidator;
    private final ComplianceAssetValidator assetValidator;
    private final ComplianceAssetMapper assetMapper;
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public List<ComplianceAssetSummaryResponse> setControlAssets(User user, UUID organizationId, UUID controlId,
                                                                 ComplianceControlAssetsRequest request) {
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, request.assetIds());

        control.getAssets().clear();
        control.getAssets().addAll(assets);
        controlRepository.saveAndFlush(control);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_ASSETS_SET, controlId, organizationId,
                assets.size());

        List<ComplianceAssetSummaryResponse> responses = new ArrayList<>();
        for (ComplianceAsset asset : assets) {
            responses.add(assetMapper.toAssetSummary(asset, criticalityCalculator.criticalityOf(
                    asset.getConfidentiality(), asset.getIntegrity(), asset.getAvailability())));
        }
        return responses;
    }
}
