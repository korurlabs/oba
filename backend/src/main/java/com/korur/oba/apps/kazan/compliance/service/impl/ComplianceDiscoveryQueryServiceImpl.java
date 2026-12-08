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
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceDiscoveryQueryService}: the sync state of the discovery sources of an organization.
 *
 * Bigger picture:
 * The review screen shows per source when it last ran, whether it failed, whether it runs now and how many finds
 * wait for review or were not seen. A source counts as running while its claim is younger than the stale limit; an
 * older claim is one a dead sync left behind, so the screen never shows a source as running forever. Only sources
 * the organization has set up are listed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceDiscoveryQueryServiceImpl implements ComplianceDiscoveryQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryQueryServiceImpl.class);

    // One collector per source the application can read; each says whether the organization set it up.
    private final List<ComplianceDiscoveryCollector> collectors;

    // Reads the stored sync state of each source of the organization.
    private final ComplianceDiscoverySourceRepository sourceRepository;

    // Counts the finds of a source that wait for review or were not seen.
    private final ComplianceAssetRepository assetRepository;

    // UTC clock that decides when a claim is old enough to count as left behind.
    private final Clock clock;

    // Records each read of the sources.
    private final LoggingService loggingService;

    /**
     * Lists the sync state of every source the organization has set up, in the order of
     * {@link ComplianceAssetSource}.
     *
     * Step 1 - Read the stored states:
     * One state row per source that ran at least once.
     *
     * Step 2 - Set the stale limit:
     * A claim older than {@link ComplianceDiscoveryConstant#CLAIM_STALE_AFTER} belongs to a dead sync.
     *
     * Step 3 - Describe each source set up:
     * Each source the organization has set up gets its state and its counts; a source never run shows no dates.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return one entry per source set up; empty when none is
     */
    @Override
    public List<ComplianceDiscoverySourceResponse> listSources(UUID organizationId) {
        // Record which organization asks for the state of its sources.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCES_LISTING, organizationId);
        // The stored state of each source that ran at least once for the organization.
        List<ComplianceDiscoverySource> storedStates = sourceRepository.findByOrganizationId(organizationId);
        // A claim taken before this moment belongs to a sync that died, so its source no longer counts as running.
        Instant staleBefore = clock.instant().minus(ComplianceDiscoveryConstant.CLAIM_STALE_AFTER);
        // Describe each source the organization has set up, with its counts.
        List<ComplianceDiscoverySourceResponse> sourceStates =
                describeEachSourceSetUp(organizationId, storedStates, staleBefore);
        // Record how many sources the organization has set up.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCES_LISTED, organizationId, sourceStates.size());
        return sourceStates;
    }

    /**
     * Purpose:
     * The state of every source the organization has set up, in the order of {@link ComplianceAssetSource}.
     *
     * Bigger picture:
     * The screen lists only sources the organization can sync, in a fixed order, so Azure and GitHub never swap
     * places between loads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param storedStates   the stored state rows of the organization
     * @param staleBefore    the moment before which a claim counts as left behind
     * @return one entry per source set up
     */
    private List<ComplianceDiscoverySourceResponse> describeEachSourceSetUp(UUID organizationId,
            List<ComplianceDiscoverySource> storedStates, Instant staleBefore) {
        List<ComplianceDiscoverySourceResponse> sourceStates = new ArrayList<>();
        // Look at every source in its fixed order, Azure before GitHub.
        for (ComplianceAssetSource source : ComplianceAssetSource.values()) {
            ComplianceDiscoveryCollector collector = findCollector(source);
            // Leave out a source the application cannot read or the organization has not connected.
            if (collector == null || !collector.isAvailable(organizationId)) {
                continue;
            }
            sourceStates.add(describeTheSource(organizationId, source, findStoredState(storedStates, source),
                    staleBefore));
        }
        return sourceStates;
    }

    /**
     * Purpose:
     * The state of one source: its last runs, its last error, whether it runs now, and its finds waiting for review
     * and not seen.
     *
     * Bigger picture:
     * The counts tell the admin what needs attention: finds waiting for review, and finds the provider no longer
     * lists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         the source
     * @param storedState    its stored state, or null before its first run
     * @param staleBefore    the moment before which a claim counts as left behind
     * @return the state of the source
     */
    private ComplianceDiscoverySourceResponse describeTheSource(UUID organizationId, ComplianceAssetSource source,
                                                                ComplianceDiscoverySource storedState,
                                                                Instant staleBefore) {
        int newCount = (int) assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                source, ComplianceAssetDiscoveryStatus.NEW);
        // A source that never ran has no dates, no error and no find that could be missing.
        if (storedState == null) {
            return new ComplianceDiscoverySourceResponse(source, null, null, null, false, newCount, 0);
        }
        int missingCount = countFindsNotSeen(organizationId, source, storedState);
        boolean running = isRunningNow(storedState, staleBefore);
        return new ComplianceDiscoverySourceResponse(source, storedState.getLastRunAt(),
                storedState.getLastSucceededAt(), storedState.getLastError(), running, newCount, missingCount);
    }

    /**
     * Purpose:
     * How many finds of the source the last successful run did not see.
     *
     * Bigger picture:
     * A find counts as missing when the last complete read did not see it; a source that never read completely has
     * no basis for that.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         the source
     * @param storedState    its stored state
     * @return the number of finds not seen; zero before the first successful run
     */
    private int countFindsNotSeen(UUID organizationId, ComplianceAssetSource source,
                                  ComplianceDiscoverySource storedState) {
        // Before the first successful run nothing was read completely, so no find counts as missing.
        if (storedState.getLastSucceededAt() == null) {
            return 0;
        }
        return (int) assetRepository.countByOrganizationIdAndSourceAndLastSeenAtBefore(organizationId, source,
                storedState.getLastSucceededAt());
    }

    /**
     * Purpose:
     * Whether a sync of the source runs now: it holds a claim taken after the stale limit.
     *
     * Bigger picture:
     * A sync that dies keeps its claim; the stale limit keeps such a source from showing as running forever.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param storedState its stored state
     * @param staleBefore the moment before which a claim counts as left behind
     * @return true when a live sync holds the source
     */
    private static boolean isRunningNow(ComplianceDiscoverySource storedState, Instant staleBefore) {
        // No claim means no sync holds the source.
        if (storedState.getRunningSince() == null) {
            return false;
        }
        // A claim from before the stale limit was left by a sync that died.
        return !storedState.getRunningSince().isBefore(staleBefore);
    }

    /**
     * Purpose:
     * The collector that reads a source.
     *
     * Bigger picture:
     * The application has at most one collector per source; a source without one is treated as not set up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param source the source
     * @return its collector, or null when the application has none for it
     */
    private ComplianceDiscoveryCollector findCollector(ComplianceAssetSource source) {
        // Look at every collector the application has.
        for (ComplianceDiscoveryCollector collector : collectors) {
            // The first collector of the source is the one that reads it.
            if (collector.source() == source) {
                return collector;
            }
        }
        return null;
    }

    /**
     * Purpose:
     * The stored state of one source among the organization's state rows.
     *
     * Bigger picture:
     * The organization has at most one state row per source, created by its first run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param storedStates the stored state rows of the organization
     * @param source       the source
     * @return its state, or null before its first run
     */
    private static ComplianceDiscoverySource findStoredState(List<ComplianceDiscoverySource> storedStates,
                                                             ComplianceAssetSource source) {
        // Look at every stored state of the organization.
        for (ComplianceDiscoverySource storedState : storedStates) {
            // The row of this source is its state.
            if (storedState.getSource() == source) {
                return storedState;
            }
        }
        return null;
    }
}
