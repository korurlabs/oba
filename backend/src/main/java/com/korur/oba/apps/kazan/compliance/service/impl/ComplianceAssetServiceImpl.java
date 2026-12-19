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

import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetService;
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
 * Implements {@link ComplianceAssetService}: the writes to an organization's asset
 * inventory.
 *
 * Bigger picture:
 * A create checks the request first, then takes the next number from the
 * organization's asset counter, whose upsert holds the key sequence row lock until the
 * transaction ends, and reads the prefix after that lock. Number and key are set
 * before the asset is first flushed, so the row is never written without them; a
 * create that fails rolls its number back. The key is fixed at creation and the
 * counter never goes down, so a delete never frees a number. The organization ADMIN
 * role is checked once per request by the access interceptor, and an asset of
 * another organization reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
public class ComplianceAssetServiceImpl implements ComplianceAssetService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetServiceImpl.class);

    // Saves and deletes the organization's assets.
    private final ComplianceAssetRepository assetRepository;

    // Copies the request fields onto a new or existing asset.
    private final ComplianceAssetMapper assetMapper;

    // Checks that the asset exists, that a retirement is explained and that no risk blocks a delete.
    private final ComplianceAssetValidator assetValidator;

    // Builds the answer of a write in the same shape as a list row.
    private final ComplianceAssetQueryService assetQueryService;

    // Hands out the next asset number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the asset key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    // Names the backup sources read through an asset, which keep the asset from being deleted.
    private final BackupSourceQueryService backupSourceQueryService;

    /**
     * Creates an asset of the organization with the next key of its asset counter.
     *
     * Step 1 - Resolve the status and validate the retirement:
     * A missing status means ACTIVE. The request is mapped to a new asset, its owner is
     * checked to be an active member of the organization, and its retirement reason is
     * checked against the status before any number is taken, so a refused request never
     * uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's asset counter, whose upsert holds the
     * key sequence row lock until the transaction ends, so two creates at once never get
     * the same number. The prefix is read after that lock and the key is formatted
     * with Locale.ROOT, so its digits stay ASCII whatever the server's locale.
     *
     * Step 3 - Store the asset:
     * Organization, number, key, status, creator and last editor are set before the
     * first flush, so the row is never written without them.
     *
     * Step 4 - Log the create and return the asset:
     * The create is logged with its key and status, and the answer has the same shape
     * as a list row.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param user           the admin who creates the asset
     * @param organizationId the organization of the request
     * @param request        the asset fields
     * @return the created asset
     */
    @Override
    @Transactional
    public ComplianceAssetDetailResponse createAsset(User user, UUID organizationId,
                                                     ComplianceAssetCreateRequest request) {
        // Record who starts to create an asset in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_CREATING, user.getId(), organizationId);

        // 1. Resolve the status and validate the retirement
        ComplianceAssetStatus status = chooseStatusOfTheNewAsset(request.status());
        // Copy the request onto a new asset and clean its texts before any check reads them.
        ComplianceAsset asset = assetMapper.toEntity(request);
        normalizeTexts(asset);
        // The owner answers for the asset's protection, so it is an active member of the organization.
        assetValidator.ensureOwnerIsMember(organizationId, asset.getOwnerId());
        // The supplier, when one is named, is a supplier of the organization in Otak.
        assetValidator.ensureSupplierIsSupplier(organizationId, asset.getSupplierId());
        // Refuse a retired asset without a reason before a number is taken, so a refused request uses none.
        assetValidator.validateRetirement(status, asset.getRetirementReason());

        // 2. Take the next number and build the key
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.ASSET);
        // Read the prefix after that lock, so the key uses the prefix in force at the moment of the number.
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.ASSET);

        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceAssetConstant.KEY_FORMAT, prefix, number);

        // 3. Store the asset
        // Set every column the row needs before the first flush, so it is never written without them.
        asset.setOrganizationId(organizationId);
        asset.setNumber(number);
        asset.setKey(key);
        asset.setStatus(status);
        asset.setCreatedById(user.getId());
        asset.setUpdatedById(user.getId());
        asset = assetRepository.saveAndFlush(asset);

        // 4. Log the create and return the asset
        // Record the key and status the asset was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_CREATED, asset.getId(), organizationId, key, status);
        // Answer in the same shape as a list row, so the screen needs no second read.
        return assetQueryService.toDetailResponse(organizationId, asset);
    }

    /**
     * Purpose:
     * Replaces the fields of an asset of the organization; the key and number stay.
     *
     * Bigger picture:
     * A missing status keeps the current one, so a client that edits only the ratings
     * does not reset the lifecycle. The owner must be an active member of the
     * organization, so an asset whose owner left is saved again only with a new owner. A
     * supplier, when one is named, must be a supplier relation of the organization in
     * Otak; an absent one clears the stored supplier, since an edit replaces every field.
     * The retirement reason is checked against the resulting status, so a retired asset
     * always says why. The version the client read
     * must be the stored one, checked by {@link ComplianceAssetValidator#ensureVersion},
     * so an edit from an older screen is refused with 409 instead of overwriting a newer
     * change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param assetId        the asset
     * @param request        the new fields and the version they are based on
     * @return the updated asset
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the asset changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceAssetDetailResponse updateAsset(User user, UUID organizationId, UUID assetId,
                                                     ComplianceAssetUpdateRequest request) {
        // Record who starts to edit which asset.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_UPDATING, assetId, user.getId(), organizationId);
        // Load the asset of this organization and refuse the edit when someone saved it after this client read it.
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        assetValidator.ensureVersion(organizationId, asset, request.version());
        // Keep the current status when the request sends none, so an edit of the ratings keeps the lifecycle.
        ComplianceAssetStatus status = chooseStatusAfterTheEdit(request.status(), asset.getStatus());
        // Copy the new fields onto the asset and clean its texts before any check reads them.
        assetMapper.updateEntity(asset, request);
        normalizeTexts(asset);
        // The owner answers for the asset's protection, so it is an active member of the organization.
        assetValidator.ensureOwnerIsMember(organizationId, asset.getOwnerId());
        // The supplier, when one is named, is a supplier of the organization in Otak.
        assetValidator.ensureSupplierIsSupplier(organizationId, asset.getSupplierId());
        // Refuse a retired asset without a reason, so a retired asset always says why.
        assetValidator.validateRetirement(status, asset.getRetirementReason());
        // Store the status and the editor of this save.
        asset.setStatus(status);
        asset.setUpdatedById(user.getId());
        asset = assetRepository.saveAndFlush(asset);
        // Record the status the asset was saved with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_UPDATED, assetId, organizationId, status);
        // Answer in the same shape as a list row, with the new version for the next update.
        return assetQueryService.toDetailResponse(organizationId, asset);
    }

    /**
     * Purpose:
     * Deletes an asset of the organization that no risk is linked to and no backup source reads.
     *
     * Bigger picture:
     * A risk is a scenario on its assets, so an asset with risks is refused with the
     * risk keys instead of leaving risks without their subject; a backup source is read
     * through its asset, so an asset with live sources is refused with their names. The control links go
     * with the row through their ON DELETE CASCADE, and the number is never reused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param assetId        the asset
     */
    @Override
    @Transactional
    public void deleteAsset(User user, UUID organizationId, UUID assetId) {
        // Record who starts to delete which asset.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_DELETING, assetId, user.getId(), organizationId);
        // Load the asset of this organization.
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        // The live backup sources read through the asset, by name.
        List<String> backupSourceNames = backupSourceQueryService.listSourceNamesByAssetId(organizationId, assetId);
        // Refuse the delete while a backup source reads the asset, before any other rule, so the answer names them.
        assetValidator.ensureNoLiveBackupSource(asset, backupSourceNames);
        // Refuse a discovered asset, and one a risk still names.
        assetValidator.ensureDeletable(asset);
        // Send the discovered parts of the asset back to review, so none points at a row that is about to go.
        resetParts(organizationId, asset);
        // Remove the row; the control links go with it through their ON DELETE CASCADE.
        assetRepository.delete(asset);
        assetRepository.flush();
        // Record that the asset is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_DELETED, assetId, organizationId);
    }

    /**
     * Purpose:
     * Sets the discovered assets that are part of the asset back to NEW, clearing the
     * part-of and the review.
     *
     * Bigger picture:
     * Runs before the delete of a keyed asset, so its parts wait for a new review rather
     * than point at a row that is about to go. This is a consequence of the delete, not a
     * client edit of the parts, so no version of theirs is checked; Hibernate still bumps
     * each part's version, so a client holding an older one is refused later.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param asset the asset about to be deleted
     */
    private void resetParts(UUID organizationId, ComplianceAsset asset) {
        // Read the finds that name the asset as the asset they are part of.
        List<ComplianceAsset> parts = assetRepository.findByOrganizationIdAndPartOfId(organizationId, asset.getId());

        // No find is part of the asset, so there is nothing to reset and nothing to log.
        if (parts.isEmpty()) {
            return;
        }

        // Goal: no find points at a deleted parent. Each part goes back to NEW without parent or reviewer, so the
        // next review decides again where it belongs.
        for (ComplianceAsset part : parts) {
            part.setDiscoveryStatus(ComplianceAssetDiscoveryStatus.NEW);
            part.setPartOfId(null);
            part.setReviewNote(null);
            part.setReviewedById(null);
            part.setReviewedAt(null);
        }
        // Store every reset part at once, before the parent row goes.
        assetRepository.saveAllAndFlush(parts);
        // Record how many parts went back to review.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_PARTS_RESET, asset.getId(), organizationId,
                parts.size());
    }

    /**
     * Purpose:
     * Chooses the status a new asset is stored with: the one the request sends, or ACTIVE.
     *
     * Bigger picture:
     * An asset that is registered is in use until someone says otherwise, so a create
     * without a status starts the lifecycle at {@link ComplianceAssetStatus#ACTIVE}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requestedStatus the status of the request, null when it sends none
     * @return the status of the new asset
     */
    private static ComplianceAssetStatus chooseStatusOfTheNewAsset(ComplianceAssetStatus requestedStatus) {
        // A create without a status starts the lifecycle as active.
        if (requestedStatus == null) {
            return ComplianceAssetStatus.ACTIVE;
        }
        return requestedStatus;
    }

    /**
     * Purpose:
     * Chooses the status an edited asset is stored with: the one the request sends, or the
     * current one.
     *
     * Bigger picture:
     * A client that edits only the ratings sends no status, and that must not reset the
     * lifecycle of the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requestedStatus the status of the request, null when it sends none
     * @param currentStatus the status the asset has now
     * @return the status of the edited asset
     */
    private static ComplianceAssetStatus chooseStatusAfterTheEdit(ComplianceAssetStatus requestedStatus,
                                                                  ComplianceAssetStatus currentStatus) {
        // An edit without a status keeps the current one.
        if (requestedStatus == null) {
            return currentStatus;
        }
        return requestedStatus;
    }

    /**
     * Purpose:
     * Normalises the texts the mapper copied onto an asset as sent: strips the required
     * text (name) and stores a blank optional text (location, description, retirementReason) as null, stripping the others.
     *
     * Bigger picture:
     * Runs right after the mapper on a create and an update, before any check reads the
     * texts, so the stored values never carry stray whitespace and an optional text has a
     * single empty state that the checks and the clients can rely on.
     * The two rules live in {@link TextUtil#strip} and {@link TextUtil#blankToNull};
     * this method only decides which field gets which.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param asset the ComplianceAsset with the request's fields, changed in place
     */
    private static void normalizeTexts(ComplianceAsset asset) {
        // Required texts are only stripped; optional texts have one empty state, null.
        asset.setName(TextUtil.strip(asset.getName()));
        asset.setLocation(TextUtil.blankToNull(asset.getLocation()));
        asset.setDescription(TextUtil.blankToNull(asset.getDescription()));
        asset.setRetirementReason(TextUtil.blankToNull(asset.getRetirementReason()));
    }
}
