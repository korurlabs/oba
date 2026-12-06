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
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceAssetServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements writes to an organization's asset inventory.
 *
 * A create checks the request first, then takes the next number from the
 * organization's asset counter, whose upsert holds the settings row lock until the
 * transaction ends, and reads the prefix after that lock. Number and key are set
 * before the asset is first flushed, so the row is never written without them; a
 * create that fails rolls its number back. The key is fixed at creation and the
 * counter never goes down, so a delete never frees a number.
 *
 * The organization ADMIN role is checked once per request by the access
 * interceptor, and an asset of another organization reads as missing.
 */
@Service
@RequiredArgsConstructor
public class ComplianceAssetServiceImpl implements ComplianceAssetService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetServiceImpl.class);

    private final ComplianceAssetRepository assetRepository;
    private final ComplianceAssetMapper assetMapper;
    private final ComplianceAssetValidator assetValidator;
    private final ComplianceAssetQueryService assetQueryService;
    private final ComplianceSettingService settingService;
    private final ComplianceSettingQueryService settingQueryService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ComplianceAssetResponse createAsset(User user, UUID organizationId, ComplianceAssetRequest request) {
        ComplianceAssetStatus status = request.status();
        if (status == null) {
            status = ComplianceAssetStatus.ACTIVE;
        }
        ComplianceAsset asset = assetMapper.toEntity(request);
        assetValidator.validateRetirement(status, asset.getRetirementReason());

        int number = settingService.nextAssetNumber(organizationId);
        String prefix = settingQueryService.getAssetKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceAssetConstant.KEY_FORMAT, prefix, number);

        asset.setOrganizationId(organizationId);
        asset.setNumber(number);
        asset.setKey(key);
        asset.setStatus(status);
        asset.setCreatedBy(user);
        asset.setUpdatedBy(user);
        asset = assetRepository.saveAndFlush(asset);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_CREATED, asset.getId(), organizationId, key, status);

        return assetQueryService.toResponse(organizationId, asset);
    }

    @Override
    @Transactional
    public ComplianceAssetResponse updateAsset(User user, UUID organizationId, UUID assetId,
                                               ComplianceAssetRequest request) {
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        // A missing status keeps the current one.
        ComplianceAssetStatus status = request.status();
        if (status == null) {
            status = asset.getStatus();
        }

        assetMapper.updateEntity(asset, request);
        assetValidator.validateRetirement(status, asset.getRetirementReason());
        asset.setStatus(status);
        asset.setUpdatedBy(user);
        asset = assetRepository.saveAndFlush(asset);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_UPDATED, assetId, organizationId, status);

        return assetQueryService.toResponse(organizationId, asset);
    }

    @Override
    @Transactional
    public void deleteAsset(User user, UUID organizationId, UUID assetId) {
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        assetValidator.ensureDeletable(asset);
        resetParts(organizationId, asset);

        // The control links go with the row through their ON DELETE CASCADE.
        assetRepository.delete(asset);
        assetRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_DELETED, assetId, organizationId);
    }

    /**
     * Sets the discovered assets that are part of the asset back to NEW, clearing the
     * part-of and the review, so they wait for a new review rather than point at a row
     * that is about to go.
     */
    private void resetParts(UUID organizationId, ComplianceAsset asset) {
        List<ComplianceAsset> parts = assetRepository.findByOrganizationIdAndPartOf_Id(organizationId, asset.getId());
        if (parts.isEmpty()) {
            return;
        }
        for (ComplianceAsset part : parts) {
            part.setDiscoveryStatus(ComplianceAssetDiscoveryStatus.NEW);
            part.setPartOf(null);
            part.setReviewNote(null);
            part.setReviewedBy(null);
            part.setReviewedAt(null);
        }
        assetRepository.saveAllAndFlush(parts);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_PARTS_RESET, asset.getId(), organizationId,
                parts.size());
    }
}
