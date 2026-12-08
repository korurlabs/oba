package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;

/**
 * Purpose:
 * Tells whether a find is missing: the last sync that read its whole source no longer returned it.
 *
 * Bigger picture:
 * Missing is derived, never stored, so a find that comes back is simply seen again. A failed sync moves neither
 * time, so an outage never makes finds look gone, and a hand-made asset has no last-seen time, so it is never
 * missing. The asset list asks the same question in the database through the missing filter of
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification#filterBy} and counts the
 * missing parts of an asset with
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository#countPartsByAssetIds}; a change
 * here changes both.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
public class ComplianceAssetMissingRule {

    /**
     * Purpose:
     * Answers whether the find was last seen before the last successful sync of its source.
     *
     * Bigger picture:
     * A sync stamps every find it sees and its own success with the same start time, so a find seen by the last
     * complete read is never before it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset                     the asset
     * @param lastSucceededAtOfItsSource start of the last complete read of the asset's source, or null when it
     *                                   never succeeded or the asset is hand-made
     * @return true when the provider no longer returns the find
     */
    public boolean isMissing(ComplianceAsset asset, Instant lastSucceededAtOfItsSource) {
        // A source that never read completely, or a hand-made asset, has nothing to compare against.
        if (lastSucceededAtOfItsSource == null || asset.getLastSeenAt() == null) {
            return false;
        }
        return asset.getLastSeenAt().isBefore(lastSucceededAtOfItsSource);
    }
}
