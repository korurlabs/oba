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
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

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

/**
 * Purpose:
 * Implements {@link ComplianceDiscoveryRecordService}: the writes of a discovery sync, each one short transaction.
 *
 * Bigger picture:
 * The sync reads the provider with no transaction open and comes here only to take the source, to store the finds
 * or to store the failure. The upsert matches finds by type and external id among the organization's assets of the
 * source, so it never touches another organization's rows, and it writes only provider columns on a known find. A
 * known find is written only when its provider data changed; otherwise only its last-seen time moves, without a new
 * version, so a reviewer's list loaded before the sync stays valid. The one exception to provider columns is the
 * owner: a source that names an owner, such as Ulak with a Mac's assigned owner, keeps the asset's owner equal to it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class ComplianceDiscoveryRecordServiceImpl implements ComplianceDiscoveryRecordService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryRecordServiceImpl.class);

    // Takes and releases the source and stores the outcome of each run.
    private final ComplianceDiscoverySourceRepository sourceRepository;

    // Reads and writes the finds of the source.
    private final ComplianceAssetRepository assetRepository;

    // UTC clock that stamps the end of a failed run.
    private final Clock clock;

    // Records each write of a run.
    private final LoggingService loggingService;

    /**
     * Takes the source for a run, creating its state row when absent.
     *
     * Step 1 - Set the stale limit:
     * A claim taken more than {@link ComplianceDiscoveryConstant#CLAIM_STALE_AFTER} before this run was left by a
     * sync that died, so this run may take it over.
     *
     * Step 2 - Take the source:
     * One conditional upsert takes the source when no live claim holds it; it answers a row only when it took it.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         AZURE, GITHUB or ULAK
     * @param runStart       the start of the run
     * @return false when another sync holds a claim younger than the stale limit
     */
    @Override
    @Transactional
    public boolean claim(UUID organizationId, ComplianceAssetSource source, Instant runStart) {
        // Record which run asks to hold which source.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCE_CLAIMING, source, organizationId);
        // A claim taken before this moment was left by a sync that died, so it no longer holds the source.
        Instant staleBefore = runStart.minus(ComplianceDiscoveryConstant.CLAIM_STALE_AFTER);
        // Take the source in one statement, so two runs that start together never both get it.
        boolean sourceTaken = !sourceRepository.claim(organizationId, source.name(), runStart, staleBefore).isEmpty();
        // Record whether this run got the source.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCE_CLAIMED, source, organizationId, sourceTaken);
        return sourceTaken;
    }

    /**
     * Stores every find of a complete read and ends the run as a success.
     *
     * Step 1 - Match the provider objects with the stored finds:
     * Stored finds are indexed by type and external id, so each provider object meets its row.
     *
     * Step 2 - Sort the provider objects:
     * An object without a row becomes a NEW find; a row with the same provider data is unchanged; a row whose data
     * differs takes the new data. The unchanged ones are chosen first, since a refreshed row no longer differs.
     *
     * Step 3 - Write:
     * New and changed finds are saved as entities, which gives a changed one a new version; unchanged ones only get
     * their last-seen time in bulk, without a new version.
     *
     * Step 4 - End the run:
     * The source is marked successful and released for the next run.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param result         the complete read of the source
     * @param runStart       the start of the run, the first and last seen of the finds
     */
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
        // Store the new finds, which then wait for a review.
        assetRepository.saveAll(newFinds);
        // Store the changed finds; the save checks their version, so a reviewer's edit in between is not lost.
        assetRepository.saveAll(changedFinds);
        // Mark the unchanged finds as seen without a new version, so a reviewer's open list stays valid.
        markUnchangedFindsSeen(organizationId, unchangedFinds, runStart);
        // End the run as a success, which releases the source for the next run.
        sourceRepository.recordSucceeded(organizationId, source.name(), runStart);
        // Record what the run wrote, split into new, changed and unchanged finds.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_UPSERTED, source, organizationId, newFinds.size(),
                changedFinds.size(), unchangedFinds.size());
    }

    /**
     * Purpose:
     * Ends a failed run: stores the error and releases the source.
     *
     * Bigger picture:
     * No find changes, so an outage never makes finds look gone, and the released source lets the next run start.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         AZURE, GITHUB or ULAK
     * @param lastError      the error code to show as the source's last error
     */
    @Override
    @Transactional
    public void recordFailed(UUID organizationId, ComplianceAssetSource source, String lastError) {
        // Record which run failed with which error.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FAILURE_RECORDING, source, organizationId, lastError);
        // Store the error with the end of the run and release the source, so the next run can start.
        sourceRepository.recordFailed(organizationId, source.name(), clock.instant(), lastError);
        // Record that the source is free again.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FAILURE_RECORDED, source, organizationId);
    }

    /**
     * Purpose:
     * The key that matches a provider object with its stored find: its type and its external id.
     *
     * Bigger picture:
     * Type and external id together identify a provider object, since an id alone may repeat across types.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param resourceType the type of the object
     * @param externalId   its id at the provider
     * @return the match key
     */
    private static String mergeKey(String resourceType, String externalId) {
        return resourceType + ComplianceDiscoveryConstant.MERGE_KEY_SEPARATOR + externalId;
    }

    /**
     * Purpose:
     * A new find: its name and location come from the provider, its category from the fixed table
     * of its type, its owner from the source when the source names one; key and C/I/A wait for the review.
     *
     * Bigger picture:
     * A find enters the register as NEW, outside the inventory, until a reviewer decides whether it is in scope,
     * part of another asset or ignored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         the source
     * @param resource       the provider object
     * @param runStart       start of the run, the first and last time the find was seen
     * @return the new find, not saved yet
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
                .ownerId(resource.ownerId())
                .firstSeenAt(runStart)
                .build();
        refresh(asset, resource, runStart);
        return asset;
    }

    /**
     * Purpose:
     * The finds the source stored before, by the key {@link #mergeKey} builds from type and external id.
     *
     * Bigger picture:
     * One read of the source's finds lets every provider object of the run be matched without a query per object.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
     * Purpose:
     * The provider objects with no stored find yet, each as a new find.
     *
     * Bigger picture:
     * Objects the provider lists for the first time are the ones a reviewer has not seen yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
     * Purpose:
     * The stored finds the provider lists with exactly the data stored for them.
     *
     * Bigger picture:
     * An unchanged find needs no entity write, so its version stays and a reviewer's open list stays valid.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
     * Purpose:
     * Writes the new provider data into the stored finds whose data changed.
     *
     * Bigger picture:
     * Only a real change at the provider gives a find a new version, so an edit made on stale data is caught.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
     * Purpose:
     * Marks the unchanged finds as seen in batches, so a large tenant stays below the database's limit of bind
     * parameters per statement.
     *
     * Bigger picture:
     * The last-seen time decides which finds count as missing, so every listed find must get it, even an unchanged
     * one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
     * Purpose:
     * The stored find of a provider object, or null when the object is new.
     *
     * Bigger picture:
     * Matching by type and external id keeps one row per provider object across runs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param storedFinds the stored finds by key
     * @param resource    the provider object
     * @return the stored find or null
     */
    private static ComplianceAsset storedFind(Map<String, ComplianceAsset> storedFinds,
                                              ComplianceDiscoveredResource resource) {
        return storedFinds.get(mergeKey(resource.resourceType().name(), resource.externalId()));
    }

    /**
     * Purpose:
     * Whether the provider data of a find differs from what is stored. Type and external id are the match key,
     * so they are equal already; the asset name and every other column belong to the reviewer and are never
     * compared or written, except the owner when the source names one.
     *
     * Bigger picture:
     * Decides between an entity write with a new version and a bulk last-seen update without one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
                || !Objects.equals(asset.getDetail(), resource.detail())
                || (resource.ownerId() != null && !resource.ownerId().equals(asset.getOwnerId()));
    }

    /**
     * Purpose:
     * Writes the provider columns, and the owner when the source names one. Name, location, category, C/I/A,
     * key, status, discovery status, part-of and review fields belong to the reviewer and are never written here.
     *
     * Bigger picture:
     * The provider owns these columns; the reviewer owns the rest, so a sync never undoes a review. A source
     * that names an owner is where the owner is decided, so a handed-over Mac moves its asset to the new owner;
     * a source that names none leaves the reviewer's owner alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param asset    the find
     * @param resource the provider object
     * @param runStart start of the run, the last time the find was seen
     */
    private static void refresh(ComplianceAsset asset, ComplianceDiscoveredResource resource, Instant runStart) {
        asset.setResourceName(resource.resourceName());
        asset.setSubscriptionId(resource.subscriptionId());
        asset.setResourceGroup(resource.resourceGroup());
        asset.setRegion(resource.region());
        asset.setTags(new LinkedHashMap<>(resource.tags()));
        asset.setDetail(resource.detail());
        asset.setLastSeenAt(runStart);
        // Only a source that names an owner decides it.
        if (resource.ownerId() != null) {
            asset.setOwnerId(resource.ownerId());
        }
    }

    /**
     * Purpose:
     * Where a new find lives, shown in the inventory until the reviewer changes it.
     *
     * Bigger picture:
     * The location is a default for the inventory; the reviewer may change it later and the sync never writes it
     * again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param source the source
     * @param region the provider region, or null
     * @return the location of the new find
     */
    private static String location(ComplianceAssetSource source, String region) {
        // A repository lives at GitHub, which has no region.
        if (source == ComplianceAssetSource.GITHUB) {
            return ComplianceDiscoveryConstant.LOCATION_GITHUB;
        }
        // A Mac lives wherever its owner works, so it is placed with the service that manages it.
        if (source == ComplianceAssetSource.ULAK) {
            return ComplianceDiscoveryConstant.LOCATION_ULAK;
        }
        // An Azure object without a region is shown as Azure alone.
        if (region == null || region.isBlank()) {
            return ComplianceDiscoveryConstant.LOCATION_AZURE;
        }
        return ComplianceDiscoveryConstant.LOCATION_AZURE + ComplianceDiscoveryConstant.LOCATION_SEPARATOR + region;
    }
}
