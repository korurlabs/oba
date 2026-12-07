package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the business rules of a discovery review: which assets a review may name, what an IN_SCOPE review needs,
 * which parent a LINKED review may use, the reason of an IGNORED review, and the risks that keep an asset in the
 * inventory.
 *
 * Bigger picture:
 * The review service runs every check here before its first write, so a review of many assets is written whole or
 * not at all. Each refusal is logged with the IDs it concerns before it is thrown. The definition of an inventory
 * asset comes from {@link ComplianceAssetInventoryRule#isInTheInventory}, so a parent and a risk link follow the
 * same rule.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceAssetReviewValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetReviewValidator.class);

    // Reads the reviewed assets scoped by organization.
    private final ComplianceAssetRepository assetRepository;

    // Finds the risks that still link to the reviewed assets.
    private final ComplianceRiskRepository riskRepository;

    // Looks up the parent of a LINKED review within the organization.
    private final ComplianceAssetValidator assetValidator;

    // Tells whether the parent belongs to the inventory, so parts hang only under an inventory asset.
    private final ComplianceAssetInventoryRule inventoryRule;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures every ID is a discovered asset of the organization and returns those assets by number.
     *
     * Bigger picture:
     * A review applies only to finds. A hand-made asset or an ID of another organization reads as not found, so the
     * existence of another tenant's asset does not leak and nothing is written. The wrong IDs travel in the error
     * values, so the client can mark them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param assetIds the IDs of the review, without duplicates
     * @return the assets, by number
     * @throws NotFoundException if an ID is no discovered asset of the organization, naming the IDs
     */
    public List<ComplianceAsset> ensureAllDiscovered(UUID organizationId, Set<UUID> assetIds) {
        List<ComplianceAsset> assets = assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                assetIds);
        // Every ID starts as refused; only a find of the organization is cleared below.
        Set<UUID> refused = new LinkedHashSet<>(assetIds);
        // Look at every asset the organization has under the reviewed IDs.
        for (ComplianceAsset asset : assets) {
            // A find may be reviewed, so its ID leaves the refused set; a hand-made asset stays refused.
            if (asset.getSource() != ComplianceAssetSource.MANUAL) {
                // Clear the find, so only unknown IDs and hand-made assets are named in the refusal.
                refused.remove(asset.getId());
            }
        }
        // Every ID is a find of the organization, so the review may go on with these assets.
        if (refused.isEmpty()) {
            return assets;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceAssetExceptionLogConstant.REVIEW_ASSETS_NOT_DISCOVERED, refused, organizationId);
        throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_DISCOVERED_ASSET_FOUND,
                Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, new ArrayList<>(refused)));
    }

    /**
     * Purpose:
     * Validates that every asset of an IN_SCOPE review ends with an owner role, confidentiality, integrity and
     * availability, taken from the review or kept from an earlier review.
     *
     * Bigger picture:
     * An inventory asset needs all four to be rated and owned, which the database check also enforces. Checked
     * before a key is handed out, so a refused review uses no number of the key counter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param assets the reviewed assets
     * @param request the review with the values it sets on every asset
     * @throws ValidationException if an asset would miss one of the four, naming the asset
     */
    public void validateInScopeComplete(UUID organizationId, List<ComplianceAsset> assets,
                                        ComplianceAssetReviewUpdateRequest request) {
        // An owner role of only spaces counts as none, as the review service treats it.
        boolean ownerRoleGiven = request.ownerRole() != null && !request.ownerRole().isBlank();
        // Look at every reviewed asset, since each must end up owned and rated.
        for (ComplianceAsset asset : assets) {
            // Each of the four comes from the review or stays from an earlier review of the asset.
            boolean complete = (ownerRoleGiven || asset.getOwnerRole() != null)
                    && (request.confidentiality() != null || asset.getConfidentiality() != null)
                    && (request.integrity() != null || asset.getIntegrity() != null)
                    && (request.availability() != null || asset.getAvailability() != null);
            // An asset that would miss one of the four refuses the whole review, naming that asset.
            if (!complete) {
                loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                        ComplianceAssetExceptionLogConstant.REVIEW_INCOMPLETE, asset.getId(), organizationId);
                throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE,
                        Map.of(ComplianceAssetConstant.FIELD_ASSET_ID, asset.getId()));
            }
        }
    }

    /**
     * Purpose:
     * Ensures the parent of a LINKED review is an inventory asset of the organization that is active, not linked
     * itself and not one of the reviewed assets, and returns it.
     *
     * Bigger picture:
     * Parts hang one level deep under an asset an auditor finds in the inventory, so a parent must be keyed and in
     * use. A parent of another organization reads as not found; a parent that cannot take parts, or none at all, is
     * a validation error naming the parent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param assetIds the IDs of the review
     * @param parentId the parent of the review, null when none was given
     * @return the parent
     * @throws NotFoundException if the organization has no asset with the parent's ID
     * @throws ValidationException if no parent was given, or the parent cannot take parts
     */
    public ComplianceAsset ensureParent(UUID organizationId, Set<UUID> assetIds, UUID parentId) {
        // A LINKED review without a parent has nothing to hang the parts under.
        if (parentId == null) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceAssetExceptionLogConstant.REVIEW_PARENT_INVALID, null, organizationId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID);
        }
        ComplianceAsset parent = assetValidator.ensureAssetExists(organizationId, parentId);
        // A parent takes parts only when it is an active inventory asset that is not itself under review.
        boolean canTakeParts = inventoryRule.isInTheInventory(parent)
                && parent.getStatus() == ComplianceAssetStatus.ACTIVE
                && !assetIds.contains(parentId);
        // A parent that can take parts is handed back; any other is refused, naming the parent.
        if (canTakeParts) {
            return parent;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceAssetExceptionLogConstant.REVIEW_PARENT_INVALID, parentId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID,
                Map.of(ComplianceAssetConstant.FIELD_PART_OF_ASSET_ID, parentId));
    }

    /**
     * Purpose:
     * Validates that an IGNORED review carries a reason.
     *
     * Bigger picture:
     * Ignoring a find is how it leaves the ISMS scope, so an auditor needs to read why. The database check refuses
     * an IGNORED row without a note too; checking here answers a 422 before anything is written.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param assetIds the IDs of the review
     * @param reviewNote the stripped reason, null when none or blank
     * @throws ValidationException if no reason was given
     */
    public void validateReviewNote(UUID organizationId, Set<UUID> assetIds, String reviewNote) {
        // A reason was given, so the auditor can read why the finds left the scope.
        if (reviewNote != null) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.REVIEW_NOTE_MISSING,
                assetIds, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_NOTE_REQUIRED);
    }

    /**
     * Purpose:
     * Ensures no risk links to an asset that a LINKED, IGNORED or NEW review would take out of the inventory.
     *
     * Bigger picture:
     * Risks attach only to inventory assets, so a review that moves an asset out would leave its risks on an asset
     * that has no place in the register. The user moves the risks to another asset first; the assets that still
     * carry risks travel in the error values.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param assetIds the IDs of the review
     * @param target the discovery status the review sets
     * @throws ConflictException if a risk links to one of the assets, naming those assets
     */
    public void ensureNoRisks(UUID organizationId, Set<UUID> assetIds, ComplianceAssetDiscoveryStatus target) {
        List<ComplianceRiskAssetLinkProjection> links = riskRepository.findAssetLinksByAssetIds(organizationId,
                assetIds);
        // No risk links to the reviewed assets, so they may leave the inventory.
        if (links.isEmpty()) {
            return;
        }
        Set<UUID> withRisks = new LinkedHashSet<>();
        // Collect each asset that still carries a risk once, so the refusal names it for the user to fix first.
        for (ComplianceRiskAssetLinkProjection link : links) {
            withRisks.add(link.getAssetId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceAssetExceptionLogConstant.REVIEW_ASSETS_HAVE_RISKS, withRisks, organizationId, target);
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS,
                Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, new ArrayList<>(withRisks)));
    }
}
