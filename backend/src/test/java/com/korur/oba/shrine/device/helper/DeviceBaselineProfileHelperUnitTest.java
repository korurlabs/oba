package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSNumber;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Pins the firewall and passcode profiles built from the device baseline: their fixed identifiers, the
 * enforced values, the stripped firewall profile and the same bytes for the same baseline.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Building the baseline profiles")
class DeviceBaselineProfileHelperUnitTest {

    // The defaults: firewall on, a five-minute screen lock and twelve-character passwords.
    private static final DeviceBaselineEntry DEFAULT_BASELINE =
            new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true);

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineProfileHelper helper;

    @BeforeEach
    void setUp() {
        helper = new DeviceBaselineProfileHelper(loggingService);
    }

    private static NSDictionary aParsedProfile(String plist) throws Exception {
        return (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
    }

    private static NSArray payloadsIn(NSDictionary profile) {
        return (NSArray) profile.objectForKey("PayloadContent");
    }

    private static boolean booleanIn(NSDictionary payload, String key) {
        return ((NSNumber) payload.objectForKey(key)).boolValue();
    }

    private static int numberIn(NSDictionary payload, String key) {
        return ((NSNumber) payload.objectForKey(key)).intValue();
    }

    @Nested
    @DisplayName("Building the firewall profile")
    class BuildFirewallProfile {

        @Test
        @DisplayName("An enforced firewall is turned on in stealth mode, without blocking every incoming connection")
        void enforcedFirewall_isOnInStealthMode() throws Exception {
            // Act: the profile is built from the defaults.
            NSDictionary profile = aParsedProfile(helper.buildFirewallProfile(organizationId, DEFAULT_BASELINE));

            // Assert: one firewall payload, on and in stealth mode.
            NSArray payloads = payloadsIn(profile);
            assertThat(payloads.count()).isEqualTo(1);
            NSDictionary firewall = (NSDictionary) payloads.objectAtIndex(0);
            assertThat(firewall.objectForKey("PayloadType").toString()).isEqualTo("com.apple.security.firewall");
            assertThat(booleanIn(firewall, "EnableFirewall")).isTrue();
            assertThat(booleanIn(firewall, "EnableStealthMode")).isTrue();
            assertThat(booleanIn(firewall, "BlockAllIncoming")).isFalse();
        }

        @Test
        @DisplayName("The firewall profile carries its fixed identifier and may not be removed by the user")
        void firewallProfile_hasItsFixedIdentifier() throws Exception {
            // Act: the profile is built from the defaults.
            NSDictionary profile = aParsedProfile(helper.buildFirewallProfile(organizationId, DEFAULT_BASELINE));

            // Assert: the identifier Kazan's baseline profile rule checks, a system profile that stays.
            assertThat(profile.objectForKey("PayloadIdentifier").toString())
                    .isEqualTo("com.korur.ulak.baseline.firewall");
            assertThat(profile.objectForKey("PayloadType").toString()).isEqualTo("Configuration");
            assertThat(profile.objectForKey("PayloadScope").toString()).isEqualTo("System");
            assertThat(booleanIn(profile, "PayloadRemovalDisallowed")).isTrue();
        }

        @Test
        @DisplayName("A baseline without the firewall gives the profile without a payload, never a firewall turned off")
        void firewallNotEnforced_givesNoPayload() throws Exception {
            // Arrange: the organization's baseline does not enforce the firewall.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, false, 300, 12, 14, "14.0", false);

            // Act: the profile is built.
            String plist = helper.buildFirewallProfile(organizationId, baseline);

            // Assert: the profile keeps its identifier and carries no firewall setting at all.
            NSDictionary profile = aParsedProfile(plist);
            assertThat(profile.objectForKey("PayloadIdentifier").toString())
                    .isEqualTo("com.korur.ulak.baseline.firewall");
            assertThat(payloadsIn(profile).count()).isZero();
            assertThat(plist).doesNotContain("EnableFirewall");
        }

        @Test
        @DisplayName("The same baseline gives the same bytes, so the stored version is kept")
        void sameBaseline_givesSameBytes() {
            // Act: the profile is built twice for the same organization.
            String first = helper.buildFirewallProfile(organizationId, DEFAULT_BASELINE);
            String second = helper.buildFirewallProfile(organizationId, DEFAULT_BASELINE);

            // Assert: both builds are identical.
            assertThat(second).isEqualTo(first);
        }

        @Test
        @DisplayName("Another organization's profile has its own UUIDs")
        void otherOrganization_getsItsOwnUuids() throws Exception {
            // Act: the profile is built for two organizations with the same baseline.
            NSDictionary ours = aParsedProfile(helper.buildFirewallProfile(organizationId, DEFAULT_BASELINE));
            NSDictionary theirs = aParsedProfile(helper.buildFirewallProfile(UUID.randomUUID(), DEFAULT_BASELINE));

            // Assert: neither the profile nor the payload shares a UUID.
            assertThat(theirs.objectForKey("PayloadUUID").toString())
                    .isNotEqualTo(ours.objectForKey("PayloadUUID").toString());
            NSDictionary ourPayload = (NSDictionary) payloadsIn(ours).objectAtIndex(0);
            NSDictionary theirPayload = (NSDictionary) payloadsIn(theirs).objectAtIndex(0);
            assertThat(theirPayload.objectForKey("PayloadUUID").toString())
                    .isNotEqualTo(ourPayload.objectForKey("PayloadUUID").toString());
        }
    }

    @Nested
    @DisplayName("Building the passcode profile")
    class BuildPasscodeProfile {

        @Test
        @DisplayName("A password is required, with the baseline's minimum length and screen lock in minutes")
        void defaults_requirePasswordLengthAndScreenLock() throws Exception {
            // Act: the profile is built from the defaults.
            NSDictionary profile = aParsedProfile(helper.buildPasscodeProfile(organizationId, DEFAULT_BASELINE));

            // Assert: one password policy with twelve characters and a lock after five idle minutes.
            NSArray payloads = payloadsIn(profile);
            assertThat(payloads.count()).isEqualTo(1);
            NSDictionary passcode = (NSDictionary) payloads.objectAtIndex(0);
            assertThat(passcode.objectForKey("PayloadType").toString())
                    .isEqualTo("com.apple.mobiledevice.passwordpolicy");
            assertThat(booleanIn(passcode, "forcePIN")).isTrue();
            assertThat(numberIn(passcode, "minLength")).isEqualTo(12);
            assertThat(numberIn(passcode, "maxInactivity")).isEqualTo(5);
        }

        @Test
        @DisplayName("The passcode profile carries its fixed identifier and may not be removed by the user")
        void passcodeProfile_hasItsFixedIdentifier() throws Exception {
            // Act: the profile is built from the defaults.
            NSDictionary profile = aParsedProfile(helper.buildPasscodeProfile(organizationId, DEFAULT_BASELINE));

            // Assert: the identifier Kazan's baseline profile rule checks, a system profile that stays.
            assertThat(profile.objectForKey("PayloadIdentifier").toString())
                    .isEqualTo("com.korur.ulak.baseline.passcode");
            assertThat(profile.objectForKey("PayloadScope").toString()).isEqualTo("System");
            assertThat(booleanIn(profile, "PayloadRemovalDisallowed")).isTrue();
        }

        @Test
        @DisplayName("A screen lock that is not a whole minute is rounded down, so the screen never locks later")
        void partMinute_isRoundedDown() throws Exception {
            // Arrange: the baseline locks the screen after two and a half minutes, with eight-character passwords.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 150, 8, 14, "14.0", false);

            // Act: the profile is built.
            NSDictionary profile = aParsedProfile(helper.buildPasscodeProfile(organizationId, baseline));

            // Assert: the Mac locks after two minutes and asks for eight characters.
            NSDictionary passcode = (NSDictionary) payloadsIn(profile).objectAtIndex(0);
            assertThat(numberIn(passcode, "maxInactivity")).isEqualTo(2);
            assertThat(numberIn(passcode, "minLength")).isEqualTo(8);
        }

        @Test
        @DisplayName("A length of sixteen, Apple's limit, is sent as minLength alone, without a regular expression")
        void lengthAtAppleLimit_isMinLengthWithoutRegex() throws Exception {
            // Arrange: the baseline asks for sixteen-character passwords.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 300, 16, 14, "14.0", false);

            // Act: the profile is built.
            NSDictionary profile = aParsedProfile(helper.buildPasscodeProfile(organizationId, baseline));

            // Assert: minLength carries the full length and no regular expression is added.
            NSDictionary passcode = (NSDictionary) payloadsIn(profile).objectAtIndex(0);
            assertThat(numberIn(passcode, "minLength")).isEqualTo(16);
            assertThat(passcode.containsKey("customRegex")).isFalse();
        }

        @Test
        @DisplayName("A length of seventeen sends minLength at Apple's limit and a regular expression for seventeen")
        void lengthAboveAppleLimit_addsRegexForTheFullLength() throws Exception {
            // Arrange: the baseline asks for seventeen-character passwords.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 300, 17, 14, "14.0", false);

            // Act: the profile is built.
            NSDictionary profile = aParsedProfile(helper.buildPasscodeProfile(organizationId, baseline));

            // Assert: minLength stays at sixteen and the regular expression asks for seventeen characters.
            NSDictionary passcode = (NSDictionary) payloadsIn(profile).objectAtIndex(0);
            assertThat(numberIn(passcode, "minLength")).isEqualTo(16);
            NSDictionary customRegex = (NSDictionary) passcode.objectForKey("customRegex");
            assertThat(customRegex.objectForKey("passwordContentRegex").toString()).isEqualTo("^.{17,}$");
            NSDictionary description = (NSDictionary) customRegex.objectForKey("passwordContentDescription");
            assertThat(description.objectForKey("default").toString())
                    .isEqualTo("The password must be at least 17 characters long.");
        }

        @Test
        @DisplayName("The baseline's longest length, sixty-four, is asked for through the regular expression")
        void longestBaselineLength_addsRegexForSixtyFour() throws Exception {
            // Arrange: the baseline asks for sixty-four-character passwords.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 300, 64, 14, "14.0", false);

            // Act: the profile is built.
            NSDictionary profile = aParsedProfile(helper.buildPasscodeProfile(organizationId, baseline));

            // Assert: minLength stays at sixteen and the regular expression asks for sixty-four characters.
            NSDictionary passcode = (NSDictionary) payloadsIn(profile).objectAtIndex(0);
            assertThat(numberIn(passcode, "minLength")).isEqualTo(16);
            NSDictionary customRegex = (NSDictionary) passcode.objectForKey("customRegex");
            assertThat(customRegex.objectForKey("passwordContentRegex").toString()).isEqualTo("^.{64,}$");
            NSDictionary description = (NSDictionary) customRegex.objectForKey("passwordContentDescription");
            assertThat(description.objectForKey("default").toString())
                    .isEqualTo("The password must be at least 64 characters long.");
        }

        @Test
        @DisplayName("The same baseline gives the same bytes, so the stored version is kept")
        void sameBaseline_givesSameBytes() {
            // Act: the profile is built twice for the same organization.
            String first = helper.buildPasscodeProfile(organizationId, DEFAULT_BASELINE);
            String second = helper.buildPasscodeProfile(organizationId, DEFAULT_BASELINE);

            // Assert: both builds are identical.
            assertThat(second).isEqualTo(first);
        }

        @Test
        @DisplayName("A changed screen lock gives different bytes, so a new version reaches the Macs")
        void changedScreenLock_givesDifferentBytes() {
            // Arrange: the same organization moves from five to ten minutes.
            DeviceBaselineEntry longerLock = new DeviceBaselineEntry(true, true, 600, 12, 14, "14.0", false);

            // Act: the profile is built before and after the change.
            String before = helper.buildPasscodeProfile(organizationId, DEFAULT_BASELINE);
            String after = helper.buildPasscodeProfile(organizationId, longerLock);

            // Assert: the content differs.
            assertThat(after).isNotEqualTo(before);
        }
    }
}
