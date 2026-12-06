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
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceAssetService}: the writes to an organization's asset
 * inventory.
 *
 * Bigger picture:
 * A create checks the request first, then takes the next number from the
 * organization's asset counter, whose upsert holds the settings row lock until the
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

    // Hands out the next asset number under the settings row lock.
    private final ComplianceSettingService settingService;

    // Reads the asset key prefix in force for the organization.
    private final ComplianceSettingQueryService settingQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Creates an asset of the organization with the next key of its asset counter.
     *
     * Step 1 - Resolve the status and validate the retirement:
     * A missing status means ACTIVE. The request is mapped to a new asset and its
     * retirement reason is checked against the status before any number is taken, so
     * a refused request never uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's asset counter, whose upsert holds the
     * settings row lock until the transaction ends, so two creates at once never get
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
     * @updated 2026-12-06
     * @param user           the admin who creates the asset
     * @param organizationId the organization of the request
     * @param request        the asset fields
     * @return the created asset
     */
    @Override
    @Transactional
    public ComplianceAssetDetailResponse createAsset(User user, UUID organizationId,
                                                     ComplianceAssetCreateRequest request) {
        // 1. Resolve the status and validate the retirement
        ComplianceAssetStatus status = request.status();
        if (status == null) {
            status = ComplianceAssetStatus.ACTIVE;
        }
        ComplianceAsset asset = assetMapper.toEntity(request);
        normalizeTexts(asset);
        assetValidator.validateRetirement(status, asset.getRetirementReason());

        // 2. Take the next number and build the key
        int number = settingService.nextAssetNumber(organizationId);
        String prefix = settingQueryService.getAssetKeyPrefix(organizationId);

        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceAssetConstant.KEY_FORMAT, prefix, number);

        // 3. Store the asset
        asset.setOrganizationId(organizationId);
        asset.setNumber(number);
        asset.setKey(key);
        asset.setStatus(status);
        asset.setCreatedById(user.getId());
        asset.setUpdatedById(user.getId());
        asset = assetRepository.saveAndFlush(asset);

        // 4. Log the create and return the asset
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_CREATED, asset.getId(), organizationId, key, status);

        return assetQueryService.toDetailResponse(organizationId, asset);
    }

    /**
     * Purpose:
     * Replaces the fields of an asset of the organization; the key and number stay.
     *
     * Bigger picture:
     * A missing status keeps the current one, so a client that edits only the ratings
     * does not reset the lifecycle. The retirement reason is checked against the
     * resulting status, so a retired asset always says why. The version the client read
     * must be the stored one, checked by {@link ComplianceAssetValidator#ensureVersion},
     * so an edit from an older screen is refused with 409 instead of overwriting a newer
     * change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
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
        // Load the asset of this organization and refuse the edit when someone saved the asset after this client read it.
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        assetValidator.ensureVersion(organizationId, asset, request.version());

        // A missing status keeps the current one.
        ComplianceAssetStatus status = request.status();
        if (status == null) {
            status = asset.getStatus();
        }

        assetMapper.updateEntity(asset, request);
        normalizeTexts(asset);
        assetValidator.validateRetirement(status, asset.getRetirementReason());
        asset.setStatus(status);
        asset.setUpdatedById(user.getId());
        asset = assetRepository.saveAndFlush(asset);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_UPDATED, assetId, organizationId, status);

        return assetQueryService.toDetailResponse(organizationId, asset);
    }

    /**
     * Purpose:
     * Deletes an asset of the organization that no risk is linked to.
     *
     * Bigger picture:
     * A risk is a scenario on its assets, so an asset with risks is refused with the
     * risk keys instead of leaving risks without their subject. The control links go
     * with the row through their ON DELETE CASCADE, and the number is never reused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param assetId        the asset
     */
    @Override
    @Transactional
    public void deleteAsset(User user, UUID organizationId, UUID assetId) {
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        assetValidator.ensureDeletable(asset);
        resetParts(organizationId, asset);

        // The control links go with the row through their ON DELETE CASCADE.
        assetRepository.delete(asset);
        assetRepository.flush();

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
        assetRepository.saveAllAndFlush(parts);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ASSET_PARTS_RESET, asset.getId(), organizationId,
                parts.size());
    }

    /**
     * Purpose:
     * Normalises the texts the mapper copied onto an asset as sent: strips the required
     * texts (name, ownerRole) and stores a blank optional text (location, description, retirementReason) as null, stripping the others.
     *
     * Bigger picture:
     * Runs right after the mapper on a create and an update, before any check reads the
     * texts, so the stored values never carry stray whitespace and an optional text has a
     * single empty state that the checks and the clients can rely on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param asset the ComplianceAsset with the request's fields, changed in place
     */
    private static void normalizeTexts(ComplianceAsset asset) {
        asset.setName(strip(asset.getName()));
        asset.setOwnerRole(strip(asset.getOwnerRole()));
        asset.setLocation(blankToNull(asset.getLocation()));
        asset.setDescription(blankToNull(asset.getDescription()));
        asset.setRetirementReason(blankToNull(asset.getRetirementReason()));
    }

    /**
     * Purpose:
     * Strips a required text, keeping a missing one missing.
     *
     * Bigger picture:
     * Bean validation has already refused a blank required text, so only the
     * surrounding whitespace is left to remove.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param value the text as sent, or null
     * @return the stripped text, or null when there was none
     */
    private static String strip(String value) {
        // A missing text stays missing; there is nothing to strip.
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Purpose:
     * Strips an optional text and turns a blank one into null.
     *
     * Bigger picture:
     * Gives an optional field one empty state, so a client clearing it with spaces stores
     * the same null as a client leaving it out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param value the text as sent, or null
     * @return the stripped text, or null when it was missing or blank
     */
    private static String blankToNull(String value) {
        // A missing or blank text is stored as null, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
