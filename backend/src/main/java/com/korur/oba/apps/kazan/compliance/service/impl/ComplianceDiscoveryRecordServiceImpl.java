package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryRecordService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

/**
 * Writes of a discovery sync. Each method is one short transaction. The upsert matches finds by
 * type and external id among the organization's assets of the source, so it never touches another
 * organization's rows, and it writes only provider columns on a known find.
 */
@Service
@RequiredArgsConstructor
public class ComplianceDiscoveryRecordServiceImpl implements ComplianceDiscoveryRecordService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryRecordServiceImpl.class);

    private final ComplianceDiscoverySourceRepository sourceRepository;
    private final ComplianceAssetRepository assetRepository;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean claim(UUID organizationId, ComplianceAssetSource source, Instant runStart) {
        Instant staleBefore = runStart.minus(ComplianceDiscoveryConstant.CLAIM_STALE_AFTER);
        return !sourceRepository.claim(organizationId, source.name(), runStart, staleBefore).isEmpty();
    }

    @Override
    @Transactional
    public void recordSucceeded(UUID organizationId, ComplianceDiscoveryResult result, Instant runStart) {
        ComplianceAssetSource source = result.source();
        List<ComplianceAsset> known = assetRepository.findByOrganizationIdAndSource(organizationId, source);
        Map<String, ComplianceAsset> byKey = new HashMap<>();
        for (ComplianceAsset asset : known) {
            byKey.put(mergeKey(asset.getResourceType().name(), asset.getExternalId()), asset);
        }

        List<ComplianceAsset> toSave = new ArrayList<>();
        int inserted = 0;
        int refreshed = 0;
        for (ComplianceDiscoveredResource resource : result.resources()) {
            ComplianceAsset asset = byKey.get(mergeKey(resource.resourceType().name(), resource.externalId()));
            if (asset == null) {
                toSave.add(newFind(organizationId, source, resource, runStart));
                inserted++;
            } else {
                refresh(asset, resource, runStart);
                toSave.add(asset);
                refreshed++;
            }
        }
        assetRepository.saveAll(toSave);
        sourceRepository.recordSucceeded(organizationId, source.name(), runStart);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_UPSERTED, source, organizationId, inserted,
                refreshed);
    }

    @Override
    @Transactional
    public void recordFailed(UUID organizationId, ComplianceAssetSource source, String lastError) {
        sourceRepository.recordFailed(organizationId, source.name(), clock.instant(), lastError);
    }

    private static String mergeKey(String resourceType, String externalId) {
        return resourceType + ComplianceDiscoveryConstant.MERGE_KEY_SEPARATOR + externalId;
    }

    /**
     * A new find: its name and location come from the provider, its category from the fixed table
     * of its type; key, owner and C/I/A wait for the review.
     */
    private static ComplianceAsset newFind(UUID organizationId, ComplianceAssetSource source,
                                           ComplianceDiscoveredResource resource, Instant runStart) {
        ComplianceAsset asset = ComplianceAsset.builder()
                .organizationId(organizationId)
                .name(resource.resourceName())
                .category(resource.resourceType().getDefaultCategory())
                .location(location(source, resource.region()))
                .source(source)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW)
                .resourceType(resource.resourceType())
                .externalId(resource.externalId())
                .firstSeenAt(runStart)
                .build();
        refresh(asset, resource, runStart);
        return asset;
    }

    /**
     * Writes the provider columns only. Name, location, category, owner, C/I/A, key, status,
     * discovery status, part-of and review fields belong to the reviewer and are never written here.
     */
    private static void refresh(ComplianceAsset asset, ComplianceDiscoveredResource resource, Instant runStart) {
        asset.setResourceName(resource.resourceName());
        asset.setSubscriptionId(resource.subscriptionId());
        asset.setResourceGroup(resource.resourceGroup());
        asset.setRegion(resource.region());
        asset.setTags(new LinkedHashMap<>(resource.tags()));
        asset.setDetail(resource.detail());
        asset.setLastSeenAt(runStart);
    }

    private static String location(ComplianceAssetSource source, String region) {
        if (source == ComplianceAssetSource.GITHUB) {
            return ComplianceDiscoveryConstant.LOCATION_GITHUB;
        }
        if (region == null || region.isBlank()) {
            return ComplianceDiscoveryConstant.LOCATION_AZURE;
        }
        return ComplianceDiscoveryConstant.LOCATION_AZURE + ComplianceDiscoveryConstant.LOCATION_SEPARATOR + region;
    }
}
