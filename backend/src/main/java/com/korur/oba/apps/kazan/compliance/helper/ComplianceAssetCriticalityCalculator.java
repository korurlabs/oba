package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Derives the criticality of an asset from its classification. The criticality is
 * never stored, so it always agrees with the three levels it comes from.
 */
@Component
public class ComplianceAssetCriticalityCalculator {

    /**
     * The criticality of an asset: the median of its confidentiality, integrity and
     * availability levels, so a level counts only when at least two of the three
     * aspects reach it.
     *
     * @param confidentiality the confidentiality level
     * @param integrity       the integrity level
     * @param availability    the availability level
     * @return the median level, or null while any level is unset, as for a discovered
     *         asset not yet reviewed in scope
     */
    public ComplianceAssetLevel criticalityOf(ComplianceAssetLevel confidentiality, ComplianceAssetLevel integrity,
                                              ComplianceAssetLevel availability) {
        if (confidentiality == null || integrity == null || availability == null) {
            return null;
        }
        int c = confidentiality.ordinal();
        int i = integrity.ordinal();
        int a = availability.ordinal();
        int median = Math.max(Math.min(c, i), Math.min(Math.max(c, i), a));
        return ComplianceAssetLevel.values()[median];
    }
}
