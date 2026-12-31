package com.korur.oba.apps.kaya.dutyaction.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;

/**
 * Purpose:
 * Pins which proposed actions count as the same action, and the exact fingerprint of one of them.
 *
 * Bigger picture:
 * Fingerprints are stored. If the way they are built changed, a repeat of an older action would no longer be found.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@DisplayName("The fingerprint of a proposed action")
class DutyActionFingerprintUtilUnitTest {

    @Nested
    @DisplayName("Building the fingerprint of an action")
    class Fingerprint {

        @Test
        @DisplayName("P7: The order in which the values are sent makes no difference")
        void valuesInAnotherOrder_giveTheSameFingerprint() {
            // Arrange: the same campaign and note, once with the campaign first and once with the note first.
            Map<String, String> campaignFirst = new LinkedHashMap<>();
            campaignFirst.put("campaign", "sample-campaign");
            campaignFirst.put("note", "Sample note");
            Map<String, String> noteFirst = new LinkedHashMap<>();
            noteFirst.put("note", "Sample note");
            noteFirst.put("campaign", "sample-campaign");

            // Act: both actions get a fingerprint.
            String fingerprint = fingerprintOfACampaignPause(campaignFirst);
            String fingerprintInAnotherOrder = fingerprintOfACampaignPause(noteFirst);

            // Assert: they count as the same action.
            assertThat(fingerprintInAnotherOrder).isEqualTo(fingerprint);
        }

        @Test
        @DisplayName("P7: The same values for another kind of action give another fingerprint")
        void anotherKind_givesAnotherFingerprint() {
            // Arrange: the values that both actions share.
            Map<String, String> values = DutyActionProposalFixture.sampleValues();

            // Act: a campaign pause and a tag pause with these values get a fingerprint.
            String campaignPause = fingerprintOfACampaignPause(values);
            String tagPause = DutyActionFingerprintUtil.fingerprint(DutyActionKind.TAGS_TAG_PAUSE, values);

            // Assert: they count as two actions.
            assertThat(tagPause).isNotEqualTo(campaignPause);
        }

        @Test
        @DisplayName("P7: The same value under another name gives another fingerprint")
        void anotherName_givesAnotherFingerprint() {
            // Act: the same text is once the campaign and once the advertisement.
            String campaign = fingerprintOfACampaignPause(Map.of("campaign", "sample"));
            String advertisement = fingerprintOfACampaignPause(Map.of("advertisement", "sample"));

            // Assert: they count as two actions.
            assertThat(advertisement).isNotEqualTo(campaign);
        }

        @Test
        @DisplayName("P7: Another value under the same name gives another fingerprint")
        void anotherValue_givesAnotherFingerprint() {
            // Arrange: the sample values, and a copy that is for another campaign.
            Map<String, String> values = DutyActionProposalFixture.sampleValues();
            Map<String, String> valuesOfAnotherCampaign = DutyActionProposalFixture.sampleValues();
            valuesOfAnotherCampaign.put("campaign", "other-campaign");

            // Act: both actions get a fingerprint.
            String fingerprint = fingerprintOfACampaignPause(values);
            String fingerprintOfAnotherCampaign = fingerprintOfACampaignPause(valuesOfAnotherCampaign);

            // Assert: they count as two actions.
            assertThat(fingerprintOfAnotherCampaign).isNotEqualTo(fingerprint);
        }

        @Test
        @DisplayName("P7: Text that moves from a name into its value gives another fingerprint")
        void textMovedFromNameToValue_givesAnotherFingerprint() {
            // Act: name and value read "abc" together in both actions, but are split at another place.
            String longName = fingerprintOfACampaignPause(Map.of("ab", "c"));
            String longValue = fingerprintOfACampaignPause(Map.of("a", "bc"));

            // Assert: they count as two actions.
            assertThat(longValue).isNotEqualTo(longName);
        }

        @Test
        @DisplayName("P7: A known action keeps its known fingerprint, also with an emoji in a value")
        void knownAction_givesTheKnownFingerprint() {
            // Arrange: a campaign with an emoji as its note.
            Map<String, String> values = Map.of("campaign", "sample-campaign", "note", "\uD83D\uDE00");

            // Act: the action gets a fingerprint.
            String fingerprint = fingerprintOfACampaignPause(values);

            // Assert: it is the SHA-256 of "18:ADS_CAMPAIGN_PAUSE8:campaign15:sample-campaign4:note2:" and the emoji.
            assertThat(fingerprint).isEqualTo("f65b1af6fffc8661cbdd0ffbee9ccd8d218d4084e95735b716fc1b175eb4bf11");
        }
    }

    // The fingerprint of pausing a campaign with the given values.
    private static String fingerprintOfACampaignPause(Map<String, String> values) {
        return DutyActionFingerprintUtil.fingerprint(DutyActionKind.ADS_CAMPAIGN_PAUSE, values);
    }
}
