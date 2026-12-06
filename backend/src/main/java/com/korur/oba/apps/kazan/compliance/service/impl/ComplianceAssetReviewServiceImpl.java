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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetReviewService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

/**
 * Reviews discovered assets in one transaction: every check runs before the first write, so a
 * review of many assets is written whole or not at all. Keys come from the organization's asset
 * key counter under its row lock, as for a hand-made asset, and are never taken back.
 */
@Service
@RequiredArgsConstructor
public class ComplianceAssetReviewServiceImpl implements ComplianceAssetReviewService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetReviewServiceImpl.class);

    private final ComplianceAssetRepository assetRepository;
    private final ComplianceRiskRepository riskRepository;
    private final ComplianceControlRepository controlRepository;
    private final ComplianceSettingRepository settingRepository;
    private final ComplianceAssetMapper assetMapper;
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;
    private final ComplianceRiskLevelCalculator riskLevelCalculator;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public List<ComplianceAssetResponse> reviewAssets(User user, UUID organizationId,
                                                      ComplianceAssetReviewRequest request) {
        Set<UUID> ids = new LinkedHashSet<>(request.assetIds());
        List<ComplianceAsset> assets = assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids);
        ensureAllDiscovered(ids, assets);

        ComplianceAssetDiscoveryStatus target = request.discoveryStatus();
        String reviewNote = blankToNull(request.reviewNote());
        ComplianceAsset parent = null;
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            ensureInScopeComplete(assets, request);
        } else if (target == ComplianceAssetDiscoveryStatus.LINKED) {
            parent = ensureParent(organizationId, ids, request.partOfAssetId());
            ensureNoRisks(organizationId, ids);
        } else if (target == ComplianceAssetDiscoveryStatus.IGNORED) {
            if (reviewNote == null) {
                throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_NOTE_REQUIRED);
            }
        } else {
            ensureNoRisks(organizationId, ids);
        }

        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            // Before any other change: raising the counter flushes the assets changed so far,
            // and an asset IN_SCOPE without its key would break the database's check.
            for (ComplianceAsset asset : assets) {
                issueKeyIfMissing(organizationId, asset);
            }
        }
        Instant now = clock.instant();
        for (ComplianceAsset asset : assets) {
            asset.setDiscoveryStatus(target);
            if (target == ComplianceAssetDiscoveryStatus.NEW) {
                asset.setPartOf(null);
                asset.setReviewNote(null);
                asset.setReviewedBy(null);
                asset.setReviewedAt(null);
                continue;
            }
            asset.setPartOf(parent);
            asset.setReviewNote(reviewNote);
            asset.setReviewedBy(user);
            asset.setReviewedAt(now);
            if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
                applyInScope(asset, request);
            }
        }
        List<ComplianceAsset> saved = assetRepository.saveAll(assets);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_REVIEWED, organizationId, saved.size(), target);

        return toResponses(organizationId, saved);
    }

    /**
     * Every ID must be a discovered asset of the organization; a hand-made asset or an ID of
     * another organization reads as not found, so nothing is written.
     */
    private static void ensureAllDiscovered(Set<UUID> ids, List<ComplianceAsset> assets) {
        if (assets.size() != ids.size()) {
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_DISCOVERED_ASSET_FOUND);
        }
        for (ComplianceAsset asset : assets) {
            if (asset.getSource() == ComplianceAssetSource.MANUAL) {
                throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_DISCOVERED_ASSET_FOUND);
            }
        }
    }

    private static void ensureInScopeComplete(List<ComplianceAsset> assets, ComplianceAssetReviewRequest request) {
        String ownerRole = blankToNull(request.ownerRole());
        for (ComplianceAsset asset : assets) {
            boolean complete = (ownerRole != null || asset.getOwnerRole() != null)
                    && (request.confidentiality() != null || asset.getConfidentiality() != null)
                    && (request.integrity() != null || asset.getIntegrity() != null)
                    && (request.availability() != null || asset.getAvailability() != null);
            if (!complete) {
                throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE);
            }
        }
    }

    /**
     * The parent must be an asset of the organization (404 otherwise), keyed, active, not linked
     * itself and not one of the assets being linked (422 otherwise).
     */
    private ComplianceAsset ensureParent(UUID organizationId, Set<UUID> ids, UUID parentId) {
        if (parentId == null) {
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID);
        }
        Optional<ComplianceAsset> found = assetRepository.findByIdAndOrganizationId(parentId, organizationId);
        if (found.isEmpty()) {
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND);
        }
        ComplianceAsset parent = found.get();
        boolean keyed = parent.getSource() == ComplianceAssetSource.MANUAL
                || parent.getDiscoveryStatus() == ComplianceAssetDiscoveryStatus.IN_SCOPE;
        if (!keyed || parent.getStatus() != ComplianceAssetStatus.ACTIVE || ids.contains(parentId)) {
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID);
        }
        return parent;
    }

    private void ensureNoRisks(UUID organizationId, Set<UUID> ids) {
        if (!riskRepository.findAssetLinksByAssetIds(organizationId, ids).isEmpty()) {
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS);
        }
    }

    /**
     * Sets the owner role and C/I/A the review carries.
     */
    private static void applyInScope(ComplianceAsset asset, ComplianceAssetReviewRequest request) {
        String ownerRole = blankToNull(request.ownerRole());
        if (ownerRole != null) {
            asset.setOwnerRole(ownerRole);
        }
        ComplianceAssetLevel confidentiality = request.confidentiality();
        if (confidentiality != null) {
            asset.setConfidentiality(confidentiality);
        }
        if (request.integrity() != null) {
            asset.setIntegrity(request.integrity());
        }
        if (request.availability() != null) {
            asset.setAvailability(request.availability());
        }
    }

    /**
     * Hands out a key to an asset that has none; an asset that had a key before keeps it.
     */
    private void issueKeyIfMissing(UUID organizationId, ComplianceAsset asset) {
        if (asset.getKey() == null) {
            int number = settingRepository.incrementAndGetAssetKeyCounter(organizationId);
            String prefix = settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)
                    .orElse(ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX);
            asset.setNumber(number);
            asset.setKey(String.format(Locale.ROOT, ComplianceAssetConstant.KEY_FORMAT, prefix, number));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_ISSUED, organizationId, asset.getKey());
        }
    }

    private List<ComplianceAssetResponse> toResponses(UUID organizationId, List<ComplianceAsset> assets) {
        List<UUID> assetIds = new ArrayList<>();
        for (ComplianceAsset asset : assets) {
            assetIds.add(asset.getId());
        }
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks = new HashMap<>();
        List<ComplianceRiskAssetLinkProjection> riskLinks = riskRepository.findAssetLinksByAssetIds(organizationId,
                assetIds);
        for (ComplianceRiskAssetLinkProjection link : riskLinks) {
            listFor(risks, link.getAssetId()).add(
                    assetMapper.toRiskSummary(link, riskLevelCalculator.levelOf(link.getRiskScore())));
        }
        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        for (ComplianceControlLinkProjection link : controlRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            listFor(controls, link.getOwnerId()).add(link);
        }
        List<ComplianceAssetResponse> responses = new ArrayList<>();
        for (ComplianceAsset asset : assets) {
            ComplianceAssetLevel criticality = criticalityCalculator.criticalityOf(asset.getConfidentiality(),
                    asset.getIntegrity(), asset.getAvailability());
            responses.add(assetMapper.toResponse(asset, criticality, listFor(risks, asset.getId()),
                    listFor(controls, asset.getId())));
        }
        return responses;
    }

    private static <T> List<T> listFor(Map<UUID, List<T>> byAsset, UUID assetId) {
        List<T> list = byAsset.get(assetId);
        if (list == null) {
            list = new ArrayList<>();
            byAsset.put(assetId, list);
        }
        return list;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
