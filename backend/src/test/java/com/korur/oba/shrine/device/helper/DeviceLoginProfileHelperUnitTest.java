package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the login profile of a Mac, read back as the property list macOS parses.
 *
 * Bigger picture:
 * macOS ignores a key it does not know, so a wrong key or a key on the wrong level would only show on a real
 * Mac as a login that never starts. These tests read every key Apple and the login extension rely on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@DisplayName("Giving a Mac its Korur login")
class DeviceLoginProfileHelperUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";
    // Characters XML must escape, so the token is proven to reach the Mac unchanged and to add no element.
    private static final String TOKEN = "test<registration>&token</string><key>Type</key>";

    private final UUID deviceId = UUID.randomUUID();
    private final LoggingService loggingService = mock(LoggingService.class);
    private final DeviceLoginProfileHelper helper = new DeviceLoginProfileHelper(loggingService);

    private static NSDictionary aParsedProfile(String plist) throws Exception {
        return (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
    }

    private static NSDictionary payloadAt(NSDictionary profile, int index) {
        return (NSDictionary) ((NSArray) profile.objectForKey("PayloadContent")).objectAtIndex(index);
    }

    private static NSDictionary dictionaryIn(NSDictionary parent, String key) {
        return (NSDictionary) parent.objectForKey(key);
    }

    private static Object valueIn(NSDictionary parent, String key) {
        return parent.objectForKey(key).toJavaObject();
    }

    @Nested
    @DisplayName("Building the login profile of a Mac")
    class BuildLoginProfile {

        @Test
        @DisplayName("The extension payload sends the realm's addresses to the login extension of the team")
        void ssoPayload_routesTheRealmToTheExtension() throws Exception {
            // Act: the profile is built and read back.
            NSDictionary sso = payloadAt(aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN)),
                    0);

            // Assert: a redirect extension of the team answers for every address under the issuer.
            assertThat(valueIn(sso, "PayloadType")).isEqualTo("com.apple.extensiblesso");
            assertThat(valueIn(sso, "PayloadIdentifier")).isEqualTo("com.korur.ulak.login.sso");
            assertThat(valueIn(sso, "ExtensionIdentifier")).isEqualTo("com.korur.login.sso");
            assertThat(valueIn(sso, "TeamIdentifier")).isEqualTo(TEAM_ID);
            assertThat(valueIn(sso, "Type")).isEqualTo("Redirect");
            assertThat((Object[]) valueIn(sso, "URLs")).containsExactly(ISSUER + "/");
        }

        @Test
        @DisplayName("The extension reads the issuer and the client it signs in with")
        void extensionData_namesTheIssuerAndTheClient() throws Exception {
            // Act: the profile is built and read back.
            NSDictionary sso = payloadAt(aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN)),
                    0);

            // Assert: exactly the two values the extension reads.
            NSDictionary extensionData = dictionaryIn(sso, "ExtensionData");
            assertThat(extensionData.allKeys()).containsExactlyInAnyOrder("issuer", "clientId");
            assertThat(valueIn(extensionData, "issuer")).isEqualTo(ISSUER);
            assertThat(valueIn(extensionData, "clientId")).isEqualTo("korur-login-mac");
        }

        @Test
        @DisplayName("Platform SSO signs in with a Secure Enclave key and names the account from the identity token")
        void platformSso_usesTheSecureEnclaveKey() throws Exception {
            // Act: the profile is built and read back.
            NSDictionary sso = payloadAt(aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN)),
                    0);

            // Assert: the method, shared device keys, registration during setup and the account names.
            NSDictionary platformSso = dictionaryIn(sso, "PlatformSSO");
            assertThat(valueIn(platformSso, "AuthenticationMethod")).isEqualTo("UserSecureEnclaveKey");
            assertThat(valueIn(platformSso, "UseSharedDeviceKeys")).isEqualTo(true);
            assertThat(valueIn(platformSso, "EnableRegistrationDuringSetup")).isEqualTo(true);
            assertThat(valueIn(platformSso, "AccountDisplayName")).isEqualTo("Korur");
            NSDictionary mapping = dictionaryIn(platformSso, "TokenToUserMapping");
            assertThat(valueIn(mapping, "AccountName")).isEqualTo("preferred_username");
            assertThat(valueIn(mapping, "FullName")).isEqualTo("name");
        }

        @Test
        @DisplayName("The registration token sits beside the PlatformSSO dictionary, unchanged by the XML around it")
        void registrationToken_isBesidePlatformSsoAndUnchanged() throws Exception {
            // Act: the profile is built with a token full of XML characters and read back.
            NSDictionary sso = payloadAt(aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN)),
                    0);

            // Assert: the token is where Apple reads it, whole, and it changed no other key.
            assertThat(valueIn(sso, "RegistrationToken")).isEqualTo(TOKEN);
            assertThat(dictionaryIn(sso, "PlatformSSO").containsKey("RegistrationToken")).isFalse();
            assertThat(valueIn(sso, "Type")).isEqualTo("Redirect");
        }

        @Test
        @DisplayName("The registration token never reaches a log line")
        void registrationToken_isNeverLogged() {
            // Act: the profile is built.
            helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN);

            // Assert: no log call carries the token; it has no other place to leak to.
            for (Invocation call : Mockito.mockingDetails(loggingService).getInvocations()) {
                assertThat(Arrays.deepToString(call.getArguments())).doesNotContain(TOKEN);
            }
        }

        @Test
        @DisplayName("The app and its extension are linked to the issuer's host as an authentication service")
        void domainsPayload_linksBothToTheHost() throws Exception {
            // Act: the profile is built and read back.
            NSDictionary domains = payloadAt(
                    aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN)), 1);

            // Assert: both applications of the team, each linked to the host without scheme or path.
            assertThat(valueIn(domains, "PayloadType")).isEqualTo("com.apple.associated-domains");
            NSArray links = (NSArray) domains.objectForKey("Configuration");
            assertThat(links.count()).isEqualTo(2);
            NSDictionary appLink = (NSDictionary) links.objectAtIndex(0);
            NSDictionary extensionLink = (NSDictionary) links.objectAtIndex(1);
            assertThat(valueIn(appLink, "ApplicationIdentifier")).isEqualTo(TEAM_ID + ".com.korur.login");
            assertThat(valueIn(extensionLink, "ApplicationIdentifier")).isEqualTo(TEAM_ID + ".com.korur.login.sso");
            assertThat((Object[]) valueIn(appLink, "AssociatedDomains")).containsExactly("authsrv:auth.example.com");
            assertThat((Object[]) valueIn(extensionLink, "AssociatedDomains"))
                    .containsExactly("authsrv:auth.example.com");
        }

        @Test
        @DisplayName("The profile covers the whole Mac under a fixed identifier, and the person may not remove it")
        void profile_isASystemProfileThatStays() throws Exception {
            // Act: the profile is built and read back.
            NSDictionary profile = aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN));

            // Assert: a system configuration profile with the identifier every newer profile replaces.
            assertThat(valueIn(profile, "PayloadType")).isEqualTo("Configuration");
            assertThat(valueIn(profile, "PayloadIdentifier")).isEqualTo("com.korur.ulak.login");
            assertThat(valueIn(profile, "PayloadScope")).isEqualTo("System");
            assertThat(valueIn(profile, "PayloadRemovalDisallowed")).isEqualTo(true);
            assertThat(((NSArray) profile.objectForKey("PayloadContent")).count()).isEqualTo(2);
        }

        @Test
        @DisplayName("Every build takes new UUIDs while the identifiers stay fixed, so a renewal replaces the profile")
        void payloadUuids_areNewForEveryBuild() throws Exception {
            // Act: the profile of the same Mac twice, with another token the second time.
            NSDictionary profile = aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, TOKEN));
            NSDictionary again = aParsedProfile(helper.buildLoginProfile(deviceId, ISSUER, TEAM_ID, "other-token"));

            // Assert: the identifiers are the same in both builds.
            assertThat(valueIn(again, "PayloadIdentifier")).isEqualTo(valueIn(profile, "PayloadIdentifier"));
            assertThat(valueIn(payloadAt(again, 0), "PayloadIdentifier"))
                    .isEqualTo(valueIn(payloadAt(profile, 0), "PayloadIdentifier"));
            assertThat(valueIn(payloadAt(again, 1), "PayloadIdentifier"))
                    .isEqualTo(valueIn(payloadAt(profile, 1), "PayloadIdentifier"));
            // Assert: every UUID differs between the builds and between the profile and its payloads.
            assertThat(valueIn(again, "PayloadUUID")).isNotEqualTo(valueIn(profile, "PayloadUUID"));
            assertThat(valueIn(payloadAt(again, 0), "PayloadUUID"))
                    .isNotEqualTo(valueIn(payloadAt(profile, 0), "PayloadUUID"));
            assertThat(valueIn(payloadAt(again, 1), "PayloadUUID"))
                    .isNotEqualTo(valueIn(payloadAt(profile, 1), "PayloadUUID"));
            assertThat(valueIn(payloadAt(profile, 0), "PayloadUUID"))
                    .isNotEqualTo(valueIn(payloadAt(profile, 1), "PayloadUUID"))
                    .isNotEqualTo(valueIn(profile, "PayloadUUID"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"https://auth example/realms/staff", "https://auth_test.example/realms/staff"})
        @DisplayName("An issuer that is not an address with a host fails instead of giving a profile without one")
        void issuerWithoutHost_fails(String issuer) {
            // Act and Assert: the build refuses the issuer, so no profile names a wrong server.
            assertThatThrownBy(() -> helper.buildLoginProfile(deviceId, issuer, TEAM_ID, TOKEN))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
