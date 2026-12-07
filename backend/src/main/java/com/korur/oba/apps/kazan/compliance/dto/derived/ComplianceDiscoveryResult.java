package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Holds everything one source holds for an organization.
 *
 * Bigger picture:
 * A collector returns it whole or throws, so a result is never a partial list; the record step
 * relies on that when it marks the finds not in it as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param source    the source that was read
 * @param resources every object found, each external id once per type
 */
public record ComplianceDiscoveryResult(

        // The source that was read.
        ComplianceAssetSource source,

        // Every object found, each external id once per type.
        List<ComplianceDiscoveredResource> resources
) {
}
