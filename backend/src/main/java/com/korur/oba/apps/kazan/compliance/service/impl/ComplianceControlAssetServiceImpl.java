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
 * Purpose:
 * Implements {@link ComplianceControlAssetService}: replaces the assets a control
 * protects.
 *
 * Bigger picture:
 * Only the join table changes, never a column of the control, so the write needs no
 * scoring lock and the compliance score stays as it is. The organization ADMIN role
 * is checked once per request by the access interceptor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlAssetServiceImpl implements ComplianceControlAssetService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlAssetServiceImpl.class);

    // Saves the control with its new asset links.
    private final ComplianceControlRepository controlRepository;

    // Checks that the control belongs to the organization.
    private final ComplianceControlValidator controlValidator;

    // Checks that every asset ID names an asset of the organization.
    private final ComplianceAssetValidator assetValidator;

    // Builds the asset summaries the replace answers with.
    private final ComplianceAssetMapper assetMapper;

    // Derives each asset's criticality for its summary.
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;

    // Records each replace for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Replaces the assets a control of the organization protects with the given list.
     *
     * Bigger picture:
     * Every ID must name an asset of the organization, or the whole replace is refused
     * naming the foreign IDs, so a control never protects another organization's
     * asset. The answer lists the new assets with their criticality, so the control
     * detail updates without a second read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the IDs of the assets the control protects from now on
     * @return the assets the control protects
     */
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
