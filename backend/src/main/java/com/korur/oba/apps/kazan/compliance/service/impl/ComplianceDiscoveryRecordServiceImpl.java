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
import java.util.Objects;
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
 * organization's rows, and it writes only provider columns on a known find. A known find is written
 * only when its provider data changed; otherwise only its last-seen time moves, without a new version,
 * so a reviewer's list loaded before the sync stays valid.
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
        // Record which source stores how many provider objects, so a run that wrote too little can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_WRITING, source, organizationId,
                result.resources().size());
        // The finds this source stored before, by type and external id, so each provider object meets its row.
        Map<String, ComplianceAsset> storedFinds = findStoredFindsByKey(organizationId, source);
        // Objects the provider lists for the first time become new finds that wait for a review.
        List<ComplianceAsset> newFinds = buildNewFinds(organizationId, result, storedFinds, runStart);
        // Stored finds the provider lists with the same data only need to be marked as seen; chosen before any
        // find is refreshed, because a refreshed find no longer differs from the provider.
        List<UUID> unchangedFinds = selectUnchangedFinds(result, storedFinds);
        // Stored finds whose provider data changed take the new data, which gives them a new version.
        List<ComplianceAsset> changedFinds = refreshChangedFinds(result, storedFinds, runStart);
        assetRepository.saveAll(newFinds);
        assetRepository.saveAll(changedFinds);
        // Mark the unchanged finds as seen without a new version, so a reviewer's open list stays valid.
        markUnchangedFindsSeen(organizationId, unchangedFinds, runStart);
        // End the run as a success, which releases the source for the next run.
        sourceRepository.recordSucceeded(organizationId, source.name(), runStart);
        // Record what the run wrote.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_UPSERTED, source, organizationId, newFinds.size(),
                changedFinds.size(), unchangedFinds.size());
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
     * The finds the source stored before, by the key {@link #mergeKey} builds from type and external id.
     *
     * @param organizationId the organization
     * @param source         the source
     * @return the stored finds by key
     */
    private Map<String, ComplianceAsset> findStoredFindsByKey(UUID organizationId, ComplianceAssetSource source) {
        Map<String, ComplianceAsset> storedFinds = new HashMap<>();
        // Index every stored find of the source by its type and external id.
        for (ComplianceAsset asset : assetRepository.findByOrganizationIdAndSource(organizationId, source)) {
            storedFinds.put(mergeKey(asset.getResourceType().name(), asset.getExternalId()), asset);
        }
        return storedFinds;
    }

    /**
     * The provider objects with no stored find yet, each as a new find.
     *
     * @param organizationId the organization
     * @param result         what the provider holds
     * @param storedFinds    the stored finds by key
     * @param runStart       start of the run, the first and last time the new finds were seen
     * @return the new finds, not saved yet
     */
    private static List<ComplianceAsset> buildNewFinds(UUID organizationId, ComplianceDiscoveryResult result,
                                                       Map<String, ComplianceAsset> storedFinds, Instant runStart) {
        List<ComplianceAsset> newFinds = new ArrayList<>();
        // Look at every object the provider lists.
        for (ComplianceDiscoveredResource resource : result.resources()) {
            // An object without a stored find is new and waits for a review.
            if (storedFind(storedFinds, resource) == null) {
                newFinds.add(newFind(organizationId, result.source(), resource, runStart));
            }
        }
        return newFinds;
    }

    /**
     * The stored finds the provider lists with exactly the data stored for them.
     *
     * @param result      what the provider holds
     * @param storedFinds the stored finds by key
     * @return the IDs of the unchanged finds
     */
    private static List<UUID> selectUnchangedFinds(ComplianceDiscoveryResult result,
                                                   Map<String, ComplianceAsset> storedFinds) {
        List<UUID> unchangedFinds = new ArrayList<>();
        // Look at every object the provider lists.
        for (ComplianceDiscoveredResource resource : result.resources()) {
            ComplianceAsset asset = storedFind(storedFinds, resource);
            // A stored find whose provider data is the same needs no write of its own.
            if (asset != null && !providerDataChanged(asset, resource)) {
                unchangedFinds.add(asset.getId());
            }
        }
        return unchangedFinds;
    }

    /**
     * Writes the new provider data into the stored finds whose data changed.
     *
     * @param result      what the provider holds
     * @param storedFinds the stored finds by key
     * @param runStart    start of the run, the last time the finds were seen
     * @return the changed finds, refreshed but not saved yet
     */
    private static List<ComplianceAsset> refreshChangedFinds(ComplianceDiscoveryResult result,
                                                             Map<String, ComplianceAsset> storedFinds,
                                                             Instant runStart) {
        List<ComplianceAsset> changedFinds = new ArrayList<>();
        // Look at every object the provider lists.
        for (ComplianceDiscoveredResource resource : result.resources()) {
            ComplianceAsset asset = storedFind(storedFinds, resource);
            // A stored find whose provider data differs takes the new data and is saved.
            if (asset != null && providerDataChanged(asset, resource)) {
                refresh(asset, resource, runStart);
                changedFinds.add(asset);
            }
        }
        return changedFinds;
    }

    /**
     * Marks the unchanged finds as seen in batches, so a large tenant stays below the database's limit of bind
     * parameters per statement.
     *
     * @param organizationId the organization
     * @param unchangedFinds the IDs of the unchanged finds
     * @param runStart       start of the run, the last time the finds were seen
     */
    private void markUnchangedFindsSeen(UUID organizationId, List<UUID> unchangedFinds, Instant runStart) {
        // Mark one batch per statement until every unchanged find is marked.
        for (int from = 0; from < unchangedFinds.size(); from += ComplianceDiscoveryConstant.SEEN_BATCH_SIZE) {
            int to = Math.min(from + ComplianceDiscoveryConstant.SEEN_BATCH_SIZE, unchangedFinds.size());
            assetRepository.markSeen(organizationId, unchangedFinds.subList(from, to), runStart);
        }
    }

    /**
     * The stored find of a provider object, or null when the object is new.
     *
     * @param storedFinds the stored finds by key
     * @param resource    the provider object
     * @return the stored find or null
     */
    private static ComplianceAsset storedFind(Map<String, ComplianceAsset> storedFinds,
                                              ComplianceDiscoveredResource resource) {
        return storedFinds.get(mergeKey(resource.resourceType().name(), resource.externalId()));
    }

    /**
     * Whether the provider data of a find differs from what is stored. Type and external id are the match key,
     * so they are equal already; the asset name and every other column belong to the reviewer and are never
     * compared or written.
     *
     * @param asset    the stored find
     * @param resource the provider object
     * @return true when at least one provider column differs
     */
    private static boolean providerDataChanged(ComplianceAsset asset, ComplianceDiscoveredResource resource) {
        return !Objects.equals(asset.getResourceName(), resource.resourceName())
                || !Objects.equals(asset.getSubscriptionId(), resource.subscriptionId())
                || !Objects.equals(asset.getResourceGroup(), resource.resourceGroup())
                || !Objects.equals(asset.getRegion(), resource.region())
                || !Objects.equals(asset.getTags(), resource.tags())
                || !Objects.equals(asset.getDetail(), resource.detail());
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
