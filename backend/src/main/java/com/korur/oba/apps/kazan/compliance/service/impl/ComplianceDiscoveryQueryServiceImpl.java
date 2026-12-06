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
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;

/**
 * Reads the sync state of the discovery sources. A source counts as running while its claim is
 * younger than the stale limit; an older claim is one a dead sync left behind.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceDiscoveryQueryServiceImpl implements ComplianceDiscoveryQueryService {

    private final List<ComplianceDiscoveryCollector> collectors;
    private final ComplianceDiscoverySourceRepository sourceRepository;
    private final ComplianceAssetRepository assetRepository;
    private final Clock clock;

    @Override
    public List<ComplianceDiscoverySourceResponse> listSources(UUID organizationId) {
        List<ComplianceDiscoverySource> states = sourceRepository.findByOrganizationId(organizationId);
        Instant staleBefore = clock.instant().minus(ComplianceDiscoveryConstant.CLAIM_STALE_AFTER);
        List<ComplianceDiscoverySourceResponse> responses = new ArrayList<>();
        for (ComplianceAssetSource source : ComplianceAssetSource.values()) {
            ComplianceDiscoveryCollector collector = findCollector(source);
            if (collector == null || !collector.isAvailable(organizationId)) {
                continue;
            }
            responses.add(toResponse(organizationId, source, findState(states, source), staleBefore));
        }
        return responses;
    }

    private ComplianceDiscoverySourceResponse toResponse(UUID organizationId, ComplianceAssetSource source,
                                                         ComplianceDiscoverySource state, Instant staleBefore) {
        int newCount = (int) assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                source, ComplianceAssetDiscoveryStatus.NEW);
        if (state == null) {
            return new ComplianceDiscoverySourceResponse(source, null, null, null, false, newCount, 0);
        }
        int missingCount = 0;
        if (state.getLastSucceededAt() != null) {
            missingCount = (int) assetRepository.countByOrganizationIdAndSourceAndLastSeenAtBefore(organizationId,
                    source, state.getLastSucceededAt());
        }
        boolean running = state.getRunningSince() != null && !state.getRunningSince().isBefore(staleBefore);
        return new ComplianceDiscoverySourceResponse(source, state.getLastRunAt(), state.getLastSucceededAt(),
                state.getLastError(), running, newCount, missingCount);
    }

    private ComplianceDiscoveryCollector findCollector(ComplianceAssetSource source) {
        for (ComplianceDiscoveryCollector collector : collectors) {
            if (collector.source() == source) {
                return collector;
            }
        }
        return null;
    }

    private static ComplianceDiscoverySource findState(List<ComplianceDiscoverySource> states,
                                                       ComplianceAssetSource source) {
        for (ComplianceDiscoverySource state : states) {
            if (state.getSource() == source) {
                return state;
            }
        }
        return null;
    }
}
