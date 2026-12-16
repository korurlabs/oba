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
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceAssetServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.embedded.ComplianceAssetReviewEmbeddedUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetReviewService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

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

    // Raises the asset key counter of the organization.
    private final KeySequenceService keySequenceService;

    // Reads the asset key prefix of the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Copies the owner and C/I/A of an IN_SCOPE review onto each find.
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
     * overwritten. IN_SCOPE must leave every asset with an owner and C/I/A, and an owner it names must be an
     * active member of the organization; LINKED needs a parent that can take parts; IGNORED needs a reason. Every target but IN_SCOPE takes the assets out of the inventory, so no risk may
     * link to them.
     *
     * Step 2 - Hand out keys:
     * For IN_SCOPE, each asset without a key gets the next number of the counter. This runs before any other change,
     * because raising the counter flushes the assets changed so far, and an IN_SCOPE asset without its key would
     * break the database's check.
     *
     * Step 3 - Apply the review:
     * NEW clears part-of, note and reviewer. Any other target sets them, and IN_SCOPE also copies the owner and
     * C/I/A the review carries through {@link ComplianceAssetMapper#applyInScope}.
     *
     * Step 4 - Save and answer:
     * The assets are saved together and answered in the shape of the asset list, each with its new version. The
     * start and the outcome of the review are logged.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param user the reviewing admin
     * @param organizationId the organization of the request
     * @param request the selected assets with their versions and the review
     * @return the reviewed assets, by number
     */
    @Override
    @Transactional
    public List<ComplianceAssetListResponse> reviewAssets(User user, UUID organizationId,
                                                          ComplianceAssetReviewUpdateRequest request) {
        // Record who starts to review how many finds in which organization, and to which status.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_REVIEWING,
                user.getId(), organizationId, request.assets().size(), request.discoveryStatus());

        // 1. Check the review
        // Each selected find comes with the version the reviewer saw; a find sent twice counts once.
        Map<UUID, Long> versionsTheReviewerRead = selectVersionsTheReviewerRead(request);
        // The finds under review, each once, in the order sent.
        Set<UUID> assetsUnderReview = versionsTheReviewerRead.keySet();
        // Only finds of this organization may be reviewed; anything else is refused before a write.
        List<ComplianceAsset> finds = reviewValidator.ensureAllDiscovered(organizationId, assetsUnderReview);
        // A find another admin changed after the table was loaded refuses the whole review with 409.
        ensureNoFindChangedSinceItWasRead(organizationId, finds, versionsTheReviewerRead);
        // The status every selected find moves to.
        ComplianceAssetDiscoveryStatus target = request.discoveryStatus();
        // A note of only spaces counts as none, so an IGNORED review still needs a real reason.
        String reviewNote = TextUtil.blankToNull(request.reviewNote());
        // Each target has its own rule; a LINKED review also gives back the parent the parts hang under.
        ComplianceAsset parent = checkWhatTheTargetNeeds(organizationId, finds, assetsUnderReview, request,
                reviewNote);
        // A review that takes the finds out of the inventory is refused while a risk still links to one of them.
        ensureNoRiskLosesItsAsset(organizationId, assetsUnderReview, target);

        // 2. Hand out keys
        // Only IN_SCOPE puts finds in the inventory, so only it hands out keys, before any other change is made.
        issueKeysToInScopeFinds(organizationId, finds, target);

        // 3. Apply the review
        // One review time for every find, so the review reads as one act in the inventory.
        Instant reviewedAt = clock.instant();
        // Every selected find gets the reviewed status and the reviewer's fields.
        applyTheReview(user, finds, request, parent, reviewNote, reviewedAt);

        // 4. Save and answer
        // Save the reviewed finds together, so their new versions come back in the answer.
        List<ComplianceAsset> reviewedFinds = assetRepository.saveAllAndFlush(finds);
        // Record how many finds the review moved and to which status.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDS_REVIEWED, organizationId, reviewedFinds.size(),
                target);
        // Answer in the shape of the asset list, so the client can replace its rows.
        return assetQueryService.toListResponses(organizationId, reviewedFinds);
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
    private static Map<UUID, Long> selectVersionsTheReviewerRead(ComplianceAssetReviewUpdateRequest request) {
        Map<UUID, Long> versionsTheReviewerRead = new LinkedHashMap<>();
        // Each entry of the review adds its asset and version; a later entry for the same asset wins.
        for (ComplianceAssetReviewEmbeddedUpdateRequest item : request.assets()) {
            versionsTheReviewerRead.put(item.assetId(), item.version());
        }
        return versionsTheReviewerRead;
    }

    /**
     * Purpose:
     * Ensures every find still has the version the reviewer read.
     *
     * Bigger picture:
     * No review overwrites a find another admin changed after the table was loaded; the first changed find refuses
     * the whole review with 409 and its stored version, through {@link ComplianceAssetValidator#ensureVersion}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param finds the reviewed finds
     * @param versionsTheReviewerRead the version per asset ID the reviewer read
     */
    private void ensureNoFindChangedSinceItWasRead(UUID organizationId, List<ComplianceAsset> finds,
                                                   Map<UUID, Long> versionsTheReviewerRead) {
        // Compare every find with the version its row showed to the reviewer.
        for (ComplianceAsset find : finds) {
            assetValidator.ensureVersion(organizationId, find, versionsTheReviewerRead.get(find.getId()));
        }
    }

    /**
     * Purpose:
     * Checks what the target status of the review needs and returns the parent of a LINKED review.
     *
     * Bigger picture:
     * IN_SCOPE needs every find owned and rated, by an owner who is an active member, LINKED a parent that can take
     * parts, IGNORED a reason; NEW needs nothing. All checks run before the first write, so a refused review changes
     * nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-16
     * @param organizationId the organization of the request
     * @param finds the reviewed finds
     * @param assetsUnderReview the IDs of the review
     * @param request the review
     * @param reviewNote the stripped reason, null when none or blank
     * @return the parent of a LINKED review, null for every other target
     */
    private ComplianceAsset checkWhatTheTargetNeeds(UUID organizationId, List<ComplianceAsset> finds,
                                                    Set<UUID> assetsUnderReview,
                                                    ComplianceAssetReviewUpdateRequest request, String reviewNote) {
        ComplianceAssetDiscoveryStatus target = request.discoveryStatus();
        ComplianceAsset parent = null;
        // Each target has its own rule; going back to NEW needs nothing.
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            // An in-scope find must end up with an owner and C/I/A.
            reviewValidator.validateInScopeComplete(organizationId, finds, request);
            // An owner the review names answers for the finds, so it is an active member; none keeps each find's own.
            if (request.ownerId() != null) {
                assetValidator.ensureOwnerIsMember(organizationId, request.ownerId());
            }
        } else if (target == ComplianceAssetDiscoveryStatus.LINKED) {
            // Linked finds hang under a parent that can take parts.
            parent = reviewValidator.ensureParent(organizationId, assetsUnderReview, request.partOfAssetId());
        } else if (target == ComplianceAssetDiscoveryStatus.IGNORED) {
            // An ignored find leaves the scope, so the auditor needs the reason.
            reviewValidator.validateReviewNote(organizationId, assetsUnderReview, reviewNote);
        }
        return parent;
    }

    /**
     * Purpose:
     * Ensures no risk links to a find that the review takes out of the inventory.
     *
     * Bigger picture:
     * Every target but IN_SCOPE takes the finds out of the inventory, and a risk on such a find would lose its
     * subject, so the user moves the risks first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assetsUnderReview the IDs of the review
     * @param target the status the review sets
     */
    private void ensureNoRiskLosesItsAsset(UUID organizationId, Set<UUID> assetsUnderReview,
                                           ComplianceAssetDiscoveryStatus target) {
        // An in-scope find stays in the inventory, so its risks keep their subject and nothing is checked.
        if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            return;
        }
        reviewValidator.ensureNoRisks(organizationId, assetsUnderReview, target);
    }

    /**
     * Purpose:
     * Hands out a key to every find of an IN_SCOPE review that has none.
     *
     * Bigger picture:
     * Every in-scope asset is citable by a key. Raising the key counter flushes the assets changed so far, so this
     * runs before the review changes any find, and an IN_SCOPE row is never flushed without its key. The prefix is
     * read once, after the first number: from then on this transaction holds the key sequence row lock, so a prefix
     * change waits for the review and every key of the review carries the same prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param finds the reviewed finds
     * @param target the status the review sets
     */
    private void issueKeysToInScopeFinds(UUID organizationId, List<ComplianceAsset> finds,
                                         ComplianceAssetDiscoveryStatus target) {
        // Only IN_SCOPE puts finds in the inventory, so any other review hands out no key.
        if (target != ComplianceAssetDiscoveryStatus.IN_SCOPE) {
            return;
        }
        // Read after the first number, so null until a find without a key comes up.
        String prefix = null;
        // Give each find the next number unless it kept a key from an earlier review.
        for (ComplianceAsset find : finds) {
            // A find that was in scope before keeps its key, so every record that cited it still finds it.
            if (find.getKey() != null) {
                continue;
            }
            // Take the next number under the key sequence row lock, so no other key gets the same one.
            int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.ASSET);
            // The first number took the row lock, so the prefix read now stays in force for the whole review.
            if (prefix == null) {
                prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.ASSET);
            }
            issueKey(organizationId, find, prefix, number);
        }
    }

    /**
     * Purpose:
     * Sets the reviewed status and the reviewer's fields on every find.
     *
     * Bigger picture:
     * NEW undoes a review, so part-of, note and reviewer go, while a key once handed out stays. Any other target sets
     * them, and IN_SCOPE also copies the owner and C/I/A the review carries through
     * {@link ComplianceAssetMapper#applyInScope}; a value left out keeps the find's own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-16
     * @param user the reviewing admin
     * @param finds the reviewed finds
     * @param request the review
     * @param parent the parent of a LINKED review, null for every other target
     * @param reviewNote the stripped reason, null when none or blank
     * @param reviewedAt the time of the review
     */
    private void applyTheReview(User user, List<ComplianceAsset> finds, ComplianceAssetReviewUpdateRequest request,
                                ComplianceAsset parent, String reviewNote, Instant reviewedAt) {
        ComplianceAssetDiscoveryStatus target = request.discoveryStatus();
        UUID parentId = null;
        // Only LINKED has a parent; every other target clears the part-of.
        if (parent != null) {
            parentId = parent.getId();
        }
        // Give every selected find the reviewed status and the reviewer's fields.
        for (ComplianceAsset find : finds) {
            find.setDiscoveryStatus(target);

            // NEW undoes a review, so the part-of, note and reviewer go; the key, once handed out, stays.
            if (target == ComplianceAssetDiscoveryStatus.NEW) {
                find.setPartOfId(null);
                find.setReviewNote(null);
                find.setReviewedById(null);
                find.setReviewedAt(null);
                // Nothing else of a NEW find changes, so the next find is taken.
                continue;
            }
            find.setPartOfId(parentId);
            find.setReviewNote(reviewNote);
            find.setReviewedById(user.getId());
            find.setReviewedAt(reviewedAt);

            // An in-scope find takes the owner and C/I/A the review carries; a value left out keeps its own.
            if (target == ComplianceAssetDiscoveryStatus.IN_SCOPE) {
                assetMapper.applyInScope(find, request.ownerId(), request.confidentiality(), request.integrity(),
                        request.availability());
            }
        }
    }

    /**
     * Purpose:
     * Gives an asset the number and the key built from the prefix and that number.
     *
     * Bigger picture:
     * A number is never reused or reassigned, so a find that went back to NEW and comes in scope again shows the
     * same key in every record that cited it; the caller only calls this for a find without a key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param asset the asset being put in scope
     * @param prefix the asset key prefix in force for the review
     * @param number the number taken from the organization's asset key counter
     */
    private void issueKey(UUID organizationId, ComplianceAsset asset, String prefix, int number) {
        asset.setNumber(number);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        asset.setKey(String.format(Locale.ROOT, ComplianceAssetConstant.KEY_FORMAT, prefix, number));
        // Record every key handed out, so the asset register can be traced to its review.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_ISSUED, organizationId, asset.getKey());
    }
}
