package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Purpose:
 * Derives the criticality of an asset from its classification.
 *
 * Bigger picture:
 * The criticality is never stored, so it always agrees with the three levels it comes
 * from. The asset mapper calls it for the inventory and for every asset summary shown
 * on a risk or a control.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
public class ComplianceAssetCriticalityCalculator {

    /**
     * Purpose:
     * Returns the median of an asset's confidentiality, integrity and availability levels.
     *
     * Bigger picture:
     * The median makes a level count only when at least two of the three aspects reach
     * it, so one extreme aspect does not set the criticality alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param confidentiality the confidentiality level
     * @param integrity       the integrity level
     * @param availability    the availability level
     * @return the median level, or null while any level is unset, as for a discovered
     *         asset not yet reviewed in scope
     */
    public ComplianceAssetLevel criticalityOf(ComplianceAssetLevel confidentiality, ComplianceAssetLevel integrity,
                                              ComplianceAssetLevel availability) {
        // An asset not yet rated on every aspect has no criticality, as for a discovered asset not yet reviewed.
        if (confidentiality == null || integrity == null || availability == null) {
            return null;
        }
        // The levels are declared from low to high, so their positions compare as the levels do.
        int confidentialityRank = confidentiality.ordinal();
        int integrityRank = integrity.ordinal();
        int availabilityRank = availability.ordinal();
        // The middle of the three ranks: a level counts only when at least two aspects reach it.
        int medianRank = Math.max(Math.min(confidentialityRank, integrityRank),
                Math.min(Math.max(confidentialityRank, integrityRank), availabilityRank));
        return ComplianceAssetLevel.values()[medianRank];
    }
}
