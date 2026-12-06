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
     * @updated 2026-12-06
     * @param confidentiality the confidentiality level
     * @param integrity       the integrity level
     * @param availability    the availability level
     * @return the median level
     */
    public ComplianceAssetLevel criticalityOf(ComplianceAssetLevel confidentiality, ComplianceAssetLevel integrity,
                                              ComplianceAssetLevel availability) {
        int c = confidentiality.ordinal();
        int i = integrity.ordinal();
        int a = availability.ordinal();
        int median = Math.max(Math.min(c, i), Math.min(Math.max(c, i), a));
        return ComplianceAssetLevel.values()[median];
    }
}
