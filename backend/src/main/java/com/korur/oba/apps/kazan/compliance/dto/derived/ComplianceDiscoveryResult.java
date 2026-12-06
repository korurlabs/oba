package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Everything one source holds for an organization. A collector returns it whole or throws, so a
 * result is never a partial list.
 *
 * @param source    the source that was read
 * @param resources every object found, each external id once per type
 */
public record ComplianceDiscoveryResult(
        ComplianceAssetSource source,
        List<ComplianceDiscoveredResource> resources
) {
}
