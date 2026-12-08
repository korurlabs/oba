package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Pins when a find counts as missing: only when it was last seen before the last successful sync of its source.
 *
 * Bigger picture:
 * A sync stamps the finds it sees and its own success with the same start time, and a failed sync moves neither,
 * so a find seen by the last complete read, a find of a source that never read completely and a hand-made asset
 * are never missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
class ComplianceAssetMissingRuleUnitTest {

    // The last complete read of the source, at 05:00 on 8 December.
    private static final Instant LAST_SUCCESS = Instant.parse("2026-12-08T05:00:00Z");

    // The rule has no dependencies, so the test builds it directly.
    private final ComplianceAssetMissingRule missingRule = new ComplianceAssetMissingRule();

    @Nested
    @DisplayName("Telling whether a find is missing at its provider")
    class IsMissing {

        @Test
        @DisplayName("A find last seen before the last complete sync of its source is missing")
        void lastSeenBeforeTheLastSuccess_isMissing() {
            // Arrange: a find the sync of the day before saw, but not the last one.
            ComplianceAsset find = aFindLastSeenAt(Instant.parse("2026-12-07T05:00:00Z"));

            // Act: the rule is asked about the find.
            boolean missing = missingRule.isMissing(find, LAST_SUCCESS);

            // Assert: the find is missing.
            assertThat(missing).isTrue();
        }

        @Test
        @DisplayName("A find the last complete sync saw is not missing")
        void seenByTheLastSuccess_isNotMissing() {
            // Arrange: a find stamped with the start of the last complete sync.
            ComplianceAsset find = aFindLastSeenAt(LAST_SUCCESS);

            // Act: the rule is asked about the find.
            boolean missing = missingRule.isMissing(find, LAST_SUCCESS);

            // Assert: the find is not missing.
            assertThat(missing).isFalse();
        }

        @Test
        @DisplayName("A find of a source that never read completely is not missing")
        void sourceNeverSucceeded_isNotMissing() {
            // Arrange: a find whose source only ever failed after a first partial attempt.
            ComplianceAsset find = aFindLastSeenAt(Instant.parse("2026-12-01T05:00:00Z"));

            // Act: the rule is asked about the find, with no last success.
            boolean missing = missingRule.isMissing(find, null);

            // Assert: the find is not missing.
            assertThat(missing).isFalse();
        }

        @Test
        @DisplayName("A hand-made asset is never missing")
        void handMadeAsset_isNeverMissing() {
            // Arrange: an asset an admin entered by hand, which no sync ever saw.
            ComplianceAsset handMadeAsset = ComplianceAsset.builder().source(ComplianceAssetSource.MANUAL).build();

            // Act: the rule is asked about the asset.
            boolean missing = missingRule.isMissing(handMadeAsset, LAST_SUCCESS);

            // Assert: the asset is not missing.
            assertThat(missing).isFalse();
        }
    }

    /**
     * Purpose:
     * Builds an Azure find last seen at the given time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param lastSeenAt when a sync last saw it
     * @return the find
     */
    private static ComplianceAsset aFindLastSeenAt(Instant lastSeenAt) {
        return ComplianceAsset.builder().source(ComplianceAssetSource.AZURE).lastSeenAt(lastSeenAt).build();
    }
}
