package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetReviewService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

/**
 * Purpose:
 * Implements {@link ComplianceAssetReviewService}: reviews discovered assets in one transaction.
 *
 * Bigger picture:
 * Every check of {@link ComplianceAssetReviewValidator} runs before the first write, so a review of many assets is
 * written whole or not at all. Keys come from the organization's asset key counter under its row lock, as for a
 * hand-made asset, and are never taken back. The answer is built by {@link ComplianceAssetQueryService}, so a
 * reviewed asset has the same shape as a row of the list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceAssetReviewServiceImpl implements ComplianceAssetReviewService {

    // Prefix that tags every log line of this service.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetReviewServiceImpl.class);

    // Saves the reviewed assets.
    private final ComplianceAssetRepository assetRepository;

    // Raises the asset key counter and reads the key prefix of the organization.
    private final ComplianceSettingRepository settingRepository;

    // Strips the optional texts of the review to null when blank.
    private final ComplianceAssetMapper assetMapper;

    // Builds the answer with the risks and controls of the reviewed assets.
    private final ComplianceAssetQueryService assetQueryService;

    // Holds the business rules of a review.
    private final ComplianceAssetReviewValidator reviewValidator;

    // Stamps the review time.
    private final Clock clock;

    // Logs the review and every key it hands out.
    private final LoggingService loggingService;

    /**
     * Reviews the selected discovered assets, all or nothing.
     *
     * Step 1 - Check the review:
     * The IDs must all be finds of the organization. IN_SCOPE must leave every asset with owner role and C/I/A;
     * LINKED needs a parent that can take parts; IGNORED needs a reason. Every target but IN_SCOPE takes the assets
     * out of the inventory, so no risk may link to them.
     *
     * Step 2 - Hand out keys:
     * For IN_SCOPE, each asset without a key gets the next number of the counter. This runs before any other change,
     * because raising the counter flushes the assets changed so far, and an IN_SCOPE asset without its key would
     * break the database's check.
     *
     * Step 3 - Apply the review:
     * NEW clears part-of, note and reviewer. Any other target sets them, and IN_SCOPE also sets the owner role and
     * C/I/A the review carries.
     *
     * Step 4 - Save and answer:
     * The assets are saved together and answered in the shape of the asset list.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the reviewing admin
     * @param organizationId the organization of the request
     * @param request the selected assets and the review
     * @return the reviewed assets, by number
     */
    @Override
    @Transactional
    public List<ComplianceAssetResponse> reviewAssets(User user, UUID organizationId,
                                                      ComplianceAssetReviewRequest request) {
        // 1. Check the review
        Set<UUID> ids = new LinkedHashSet<>(request.assetIds());
        List<ComplianceAsset> assets = reviewValidator.ensureAllDiscovered(organizationId, ids);
        ComplianceAssetDiscoveryStatus target = request.discoveryStatus();
        String reviewNote = assetMapper.blankToNull(request.reviewNote());
        ComplianceAsset parent = null;
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            reviewValidator.validateInScopeComplete(organizationId, assets, request);
        } else if (target == ComplianceAssetDiscoveryStatus.LINKED) {
            parent = reviewValidator.ensureParent(organizationId, ids, request.partOfAssetId());
        } else if (target == ComplianceAssetDiscoveryStatus.IGNORED) {
            reviewValidator.validateReviewNote(organizationId, ids, reviewNote);
        }
        if (target != ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            reviewValidator.ensureNoRisks(organizationId, ids, target);
        }

        // 2. Hand out keys
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            for (ComplianceAsset asset : assets) {
                issueKeyIfMissing(organizationId, asset);
            }
        }

        // 3. Apply the review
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

        // 4. Save and answer
        List<ComplianceAsset> saved = assetRepository.saveAll(assets);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_REVIEWED, organizationId, saved.size(), target);
        return assetQueryService.toResponses(organizationId, saved);
    }

    /**
     * Purpose:
     * Sets the owner role and C/I/A the review carries; a value the review leaves out keeps the asset's own.
     *
     * Bigger picture:
     * Lets a find that was IN_SCOPE before go back in scope without retyping its ratings.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param asset the asset being put in scope
     * @param request the review
     */
    private void applyInScope(ComplianceAsset asset, ComplianceAssetReviewRequest request) {
        String ownerRole = assetMapper.blankToNull(request.ownerRole());
        if (ownerRole != null) {
            asset.setOwnerRole(ownerRole);
        }
        if (request.confidentiality() != null) {
            asset.setConfidentiality(request.confidentiality());
        }
        if (request.integrity() != null) {
            asset.setIntegrity(request.integrity());
        }
        if (request.availability() != null) {
            asset.setAvailability(request.availability());
        }
    }

    /**
     * Purpose:
     * Hands out a key to an asset that has none; an asset that had a key before keeps it.
     *
     * Bigger picture:
     * A number is never reused or reassigned, so a find that went back to NEW and comes in scope again shows the
     * same key in every record that cited it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param asset the asset being put in scope
     */
    private void issueKeyIfMissing(UUID organizationId, ComplianceAsset asset) {
        if (asset.getKey() != null) {
            return;
        }
        int number = settingRepository.incrementAndGetAssetKeyCounter(organizationId);
        String prefix = settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX);
        asset.setNumber(number);
        asset.setKey(String.format(Locale.ROOT, ComplianceAssetConstant.KEY_FORMAT, prefix, number));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_ISSUED, organizationId, asset.getKey());
    }
}
