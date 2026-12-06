package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewItemRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetReviewService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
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
 * hand-made asset, and are never taken back. Each selected find carries the version the reviewer read, so a find
 * changed since is refused with 409 instead of overwritten. The answer is built by
 * {@link ComplianceAssetQueryService}, so a reviewed asset has the same shape as a row of the list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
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

    // Copies the owner role and C/I/A of an IN_SCOPE review onto each find.
    private final ComplianceAssetMapper assetMapper;

    // Refuses a review of a find that changed since the reviewer read it.
    private final ComplianceAssetValidator assetValidator;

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
     * The IDs must all be finds of the organization, and each must still have the version the reviewer read, checked
     * by {@link ComplianceAssetValidator#ensureVersion}, so a find changed since the table was loaded is never
     * overwritten. IN_SCOPE must leave every asset with owner role and C/I/A; LINKED needs a parent that can take
     * parts; IGNORED needs a reason. Every target but IN_SCOPE takes the assets out of the inventory, so no risk may
     * link to them.
     *
     * Step 2 - Hand out keys:
     * For IN_SCOPE, each asset without a key gets the next number of the counter. This runs before any other change,
     * because raising the counter flushes the assets changed so far, and an IN_SCOPE asset without its key would
     * break the database's check.
     *
     * Step 3 - Apply the review:
     * NEW clears part-of, note and reviewer. Any other target sets them, and IN_SCOPE also copies the owner role and
     * C/I/A the review carries through {@link ComplianceAssetMapper#applyInScope}.
     *
     * Step 4 - Save and answer:
     * The assets are saved together and answered in the shape of the asset list, each with its new version.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reviewing admin
     * @param organizationId the organization of the request
     * @param request the selected assets with their versions and the review
     * @return the reviewed assets, by number
     */
    @Override
    @Transactional
    public List<ComplianceAssetListResponse> reviewAssets(User user, UUID organizationId,
                                                          ComplianceAssetReviewRequest request) {
        // 1. Check the review
        Map<UUID, Long> versions = versionsById(request);
        Set<UUID> ids = versions.keySet();
        List<ComplianceAsset> assets = reviewValidator.ensureAllDiscovered(organizationId, ids);

        // Goal: no review overwrites a find another admin changed after this table was loaded. Each find must still
        // have the version its row showed, otherwise the whole review is refused with 409 and the stored version.
        for (ComplianceAsset asset : assets) {
            assetValidator.ensureVersion(organizationId, asset, versions.get(asset.getId()));
        }
        ComplianceAssetDiscoveryStatus target = request.discoveryStatus();
        String reviewNote = blankToNull(request.reviewNote());
        ComplianceAsset parent = null;

        // Each target has its own rule: IN_SCOPE needs complete ratings, LINKED a valid parent, IGNORED a reason.
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            reviewValidator.validateInScopeComplete(organizationId, assets, request);
        } else if (target == ComplianceAssetDiscoveryStatus.LINKED) {
            parent = reviewValidator.ensureParent(organizationId, ids, request.partOfAssetId());
        } else if (target == ComplianceAssetDiscoveryStatus.IGNORED) {
            reviewValidator.validateReviewNote(organizationId, ids, reviewNote);
        }

        // Every target but IN_SCOPE takes the assets out of the inventory, which a linked risk would lose its subject to.
        if (target != ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            reviewValidator.ensureNoRisks(organizationId, ids, target);
        }

        // 2. Hand out keys
        // Only IN_SCOPE puts assets in the inventory, so only it hands out keys.
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            // Goal: every in-scope asset is citable by a key. Each asset without one gets the next number.
            for (ComplianceAsset asset : assets) {
                issueKeyIfMissing(organizationId, asset);
            }
        }

        // 3. Apply the review
        Instant now = clock.instant();
        UUID parentId = null;
        // Only LINKED has a parent; every other target clears the part-of.
        if (parent != null) {
            parentId = parent.getId();
        }
        String ownerRole = blankToNull(request.ownerRole());

        // Goal: every selected find gets the reviewed status and the reviewer's fields in one pass.
        for (ComplianceAsset asset : assets) {
            asset.setDiscoveryStatus(target);

            // NEW undoes a review, so the part-of, note and reviewer go; the key, once handed out, stays.
            if (target == ComplianceAssetDiscoveryStatus.NEW) {
                asset.setPartOfId(null);
                asset.setReviewNote(null);
                asset.setReviewedById(null);
                asset.setReviewedAt(null);
                continue;
            }
            asset.setPartOfId(parentId);
            asset.setReviewNote(reviewNote);
            asset.setReviewedById(user.getId());
            asset.setReviewedAt(now);

            // An in-scope find takes the owner role and C/I/A the review carries; a value left out keeps its own.
            if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
                assetMapper.applyInScope(asset, ownerRole, request.confidentiality(), request.integrity(),
                        request.availability());
            }
        }

        // 4. Save and answer
        List<ComplianceAsset> saved = assetRepository.saveAllAndFlush(assets);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_REVIEWED, organizationId, saved.size(), target);
        return assetQueryService.toListResponses(organizationId, saved);
    }

    /**
     * Purpose:
     * Collects the selected asset IDs of a review with the version the reviewer read for each, in the order sent.
     *
     * Bigger picture:
     * The IDs drive the lookups of the review and the versions its 409 check. An ID sent twice counts once, with the
     * version of its last entry, so a doubled row in the client cannot review an asset twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param request the review
     * @return the version per asset ID, in the order sent
     */
    private static Map<UUID, Long> versionsById(ComplianceAssetReviewRequest request) {
        Map<UUID, Long> versions = new LinkedHashMap<>();
        // Goal: one lookup set and one version per asset. Each entry of the review adds its asset and version.
        for (ComplianceAssetReviewItemRequest item : request.assets()) {
            versions.put(item.assetId(), item.version());
        }
        return versions;
    }

    /**
     * Purpose:
     * Strips an optional text of the review and turns a blank one into null.
     *
     * Bigger picture:
     * Gives the owner role and the review note one empty state, so a reviewer who types only spaces is treated like
     * one who leaves the field out: an IGNORED review then needs a real reason, and an IN_SCOPE review keeps the
     * asset's own owner role.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param value the text as sent, or null
     * @return the stripped text, or null when it was missing or blank
     */
    private static String blankToNull(String value) {
        // A missing or blank text is treated as not given, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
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
        // A find that was in scope before keeps its key, so every record that cited it still finds it.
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
