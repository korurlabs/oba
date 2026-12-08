package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Tells whether an asset belongs to the asset inventory: made by hand, or a find reviewed as IN_SCOPE.
 *
 * Bigger picture:
 * Only an inventory asset carries a key, an owner and C/I/A, so only it may be the subject of a risk, be protected
 * by a control or take parts. This is the one definition of the inventory, shared by the link checks of
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator} and the parent check of
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator}, so the rule cannot drift
 * between them. The asset list asks the same question in the database through the inventory filter of
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification#filterBy}, so the
 * Inventory tab and the pickers offer exactly the assets these checks accept; a change here changes that filter
 * too.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
@Component
public class ComplianceAssetInventoryRule {

    /**
     * Purpose:
     * Answers whether the asset belongs to the inventory.
     *
     * Bigger picture:
     * A find set back to NEW keeps its key but leaves the inventory, so the review status decides, not the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param asset the asset
     * @return true for a hand-made asset or an IN_SCOPE find
     */
    public boolean isInTheInventory(ComplianceAsset asset) {
        // An asset made by hand is in the inventory from its creation.
        if (asset.getSource() == ComplianceAssetSource.MANUAL) {
            return true;
        }
        // A find is in the inventory only while its review says IN_SCOPE.
        return asset.getDiscoveryStatus() == ComplianceAssetDiscoveryStatus.IN_SCOPE;
    }
}
