package com.korur.oba.apps.kazan.compliance.dto.internal;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * Holds how one enrolled Mac did on every device rule at one check.
 *
 * Bigger picture:
 * The Mac is named by its serial number, the external id of its discovered asset, so findings and evidence can tie
 * each result to the asset the discovery sync keeps.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param serialNumber the Mac's serial number
 * @param results      one result per device rule, in the order of the rule keys
 */
public record ComplianceDevicePostureInternal(

        // The Mac's serial number, the external id of its discovered asset.
        String serialNumber,

        // One result per device rule.
        List<ComplianceDeviceRuleResultInternal> results
) {
}
