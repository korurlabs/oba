package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSString;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.helper.DeviceLoginProfileHelperLogConstant;

/**
 * Purpose:
 * Builds the configuration profile that gives one Mac its Korur login: Apple Platform SSO with a key in the
 * Secure Enclave, served by the login app's extension.
 *
 * Bigger picture:
 * The profile carries the registration token of exactly one Mac, so it is built per Mac, stored only as an
 * encrypted command and never logged. Every value goes into the property list through its writer, which
 * escapes it, so a token or setting can never add a key or end an element.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class DeviceLoginProfileHelper {

    // Tags every log line of this helper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginProfileHelper.class);

    // Records each build by the Mac and the issuer, never by the token.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds the login profile of one Mac: the single sign-on payload with its Platform SSO settings and
     * registration token, and the payload that links the login app to the issuer's host.
     *
     * Bigger picture:
     * macOS runs a redirect extension only for hosts associated with it, so the link travels in the same
     * profile. The issuer and the team id must be the organization's stored login settings, which were checked
     * against the issuer and team id rules when they were saved; the token must be the one the login server
     * issued for this Mac. An issuer that is not an address with a host fails with an IllegalArgumentException.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param deviceId          the Mac
     * @param issuer            the issuer of the login server's realm, without a trailing slash
     * @param teamId            the Apple team that signs the login app
     * @param registrationToken the single-use token the Mac registers its keys with
     * @return the profile as an XML property list, unsigned
     */
    public String buildLoginProfile(UUID deviceId, String issuer, String teamId, String registrationToken) {
        // Record the start; the token is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceLoginProfileHelperLogConstant.BUILDING_LOGIN_PROFILE, deviceId, issuer);
        // The frame of the payload macOS asks at every sign-in.
        NSDictionary ssoPayload = buildPayload(deviceId, DeviceLoginProfileConstant.SSO_PAYLOAD_TYPE,
                DeviceLoginProfileConstant.SSO_PAYLOAD_IDENTIFIER, DeviceLoginProfileConstant.PROFILE_DISPLAY_NAME);
        // Which extension answers for the realm's addresses, and what the extension itself reads.
        addExtensionSettings(ssoPayload, issuer, teamId);
        // Sign-in with a Secure Enclave key, as Platform SSO settings.
        ssoPayload.put(DeviceLoginProfileConstant.KEY_PLATFORM_SSO, buildPlatformSso());
        // Apple reads the token beside the PlatformSSO dictionary, not inside it.
        ssoPayload.put(DeviceLoginProfileConstant.KEY_REGISTRATION_TOKEN, new NSString(registrationToken));
        // The frame of the payload that links the app to the issuer's host.
        NSDictionary domainsPayload = buildPayload(deviceId, DeviceLoginProfileConstant.DOMAINS_PAYLOAD_TYPE,
                DeviceLoginProfileConstant.DOMAINS_PAYLOAD_IDENTIFIER,
                DeviceLoginProfileConstant.DOMAINS_PAYLOAD_DISPLAY_NAME);
        // The app and its extension serve the issuer's host as an authentication service.
        domainsPayload.put(DeviceLoginProfileConstant.KEY_CONFIGURATION, buildDomainLinks(issuer, teamId));
        // The profile around both, for the whole Mac; the person may not remove it.
        NSArray payloads = new NSArray(ssoPayload, domainsPayload);
        NSDictionary profile = buildProfileFrame(deviceId, payloads);
        // Record the end by the number of payloads.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.LOGIN_PROFILE_BUILT,
                deviceId, payloads.count());
        return profile.toXMLPropertyList();
    }

    // The keys every payload has; the UUID is derived from the Mac and the payload identifier.
    private NSDictionary buildPayload(UUID deviceId, String type, String identifier, String displayName) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_STARTING,
                "buildPayload");
        String uuidName = String.format(DeviceLoginProfileConstant.PAYLOAD_UUID_NAME_FORMAT, deviceId, identifier);
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, type);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER, identifier);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID,
                UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString());
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME, displayName);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_FINISHED,
                "buildPayload");
        return payload;
    }

    // The extension, its team and the realm's addresses it answers for, and the settings only it reads.
    private void addExtensionSettings(NSDictionary ssoPayload, String issuer, String teamId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_STARTING,
                "addExtensionSettings");
        ssoPayload.put(DeviceLoginProfileConstant.KEY_EXTENSION_IDENTIFIER,
                DeviceLoginProfileConstant.LOGIN_EXTENSION_IDENTIFIER);
        ssoPayload.put(DeviceLoginProfileConstant.KEY_TEAM_IDENTIFIER, new NSString(teamId));
        ssoPayload.put(DeviceLoginProfileConstant.KEY_TYPE, DeviceLoginProfileConstant.TYPE_REDIRECT);
        ssoPayload.put(DeviceLoginProfileConstant.KEY_URLS,
                new NSArray(new NSString(String.format(DeviceLoginProfileConstant.URL_PREFIX_FORMAT, issuer))));
        NSDictionary extensionData = new NSDictionary();
        extensionData.put(DeviceLoginProfileConstant.EXTENSION_DATA_ISSUER, new NSString(issuer));
        extensionData.put(DeviceLoginProfileConstant.EXTENSION_DATA_CLIENT_ID,
                DeviceLoginProfileConstant.LOGIN_CLIENT_ID);
        ssoPayload.put(DeviceLoginProfileConstant.KEY_EXTENSION_DATA, extensionData);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_FINISHED,
                "addExtensionSettings");
    }

    // Sign-in with a Secure Enclave key, registered during Setup Assistant when the Mac is set up.
    private NSDictionary buildPlatformSso() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_STARTING,
                "buildPlatformSso");
        NSDictionary platformSso = new NSDictionary();
        platformSso.put(DeviceLoginProfileConstant.KEY_AUTHENTICATION_METHOD,
                DeviceLoginProfileConstant.AUTHENTICATION_METHOD_SECURE_ENCLAVE);
        // Registration during setup needs device keys shared by every user of the Mac.
        platformSso.put(DeviceLoginProfileConstant.KEY_USE_SHARED_DEVICE_KEYS, true);
        platformSso.put(DeviceLoginProfileConstant.KEY_ENABLE_REGISTRATION_DURING_SETUP, true);
        platformSso.put(DeviceLoginProfileConstant.KEY_ACCOUNT_DISPLAY_NAME,
                DeviceLoginProfileConstant.ACCOUNT_DISPLAY_NAME);
        // The local account takes its names from the identity token.
        NSDictionary mapping = new NSDictionary();
        mapping.put(DeviceLoginProfileConstant.KEY_ACCOUNT_NAME, DeviceLoginProfileConstant.CLAIM_ACCOUNT_NAME);
        mapping.put(DeviceLoginProfileConstant.KEY_FULL_NAME, DeviceLoginProfileConstant.CLAIM_FULL_NAME);
        platformSso.put(DeviceLoginProfileConstant.KEY_TOKEN_TO_USER_MAPPING, mapping);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_FINISHED,
                "buildPlatformSso");
        return platformSso;
    }

    // Links the app and its extension to the issuer's host, without scheme or path, as an authentication service.
    private NSArray buildDomainLinks(String issuer, String teamId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_STARTING,
                "buildDomainLinks");
        String issuerHost = URI.create(issuer).getHost();
        // Without a host the link would name no server and the extension would never run, so the build fails.
        if (issuerHost == null) {
            throw new IllegalArgumentException(DeviceLoginProfileConstant.ISSUER_WITHOUT_HOST_MESSAGE);
        }
        String authService = String.format(DeviceLoginProfileConstant.AUTH_SERVICE_FORMAT, issuerHost);
        NSDictionary appLink = new NSDictionary();
        appLink.put(DeviceLoginProfileConstant.KEY_APPLICATION_IDENTIFIER,
                new NSString(String.format(DeviceLoginProfileConstant.APPLICATION_IDENTIFIER_FORMAT, teamId,
                        DeviceLoginProfileConstant.LOGIN_APP_IDENTIFIER)));
        appLink.put(DeviceLoginProfileConstant.KEY_ASSOCIATED_DOMAINS, new NSArray(new NSString(authService)));
        NSDictionary extensionLink = new NSDictionary();
        extensionLink.put(DeviceLoginProfileConstant.KEY_APPLICATION_IDENTIFIER,
                new NSString(String.format(DeviceLoginProfileConstant.APPLICATION_IDENTIFIER_FORMAT, teamId,
                        DeviceLoginProfileConstant.LOGIN_EXTENSION_IDENTIFIER)));
        extensionLink.put(DeviceLoginProfileConstant.KEY_ASSOCIATED_DOMAINS, new NSArray(new NSString(authService)));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_FINISHED,
                "buildDomainLinks");
        return new NSArray(appLink, extensionLink);
    }

    // The profile frame: a system profile under the fixed identifier, so a newer one replaces it on the Mac.
    private NSDictionary buildProfileFrame(UUID deviceId, NSArray payloads) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_STARTING,
                "buildProfileFrame");
        String uuidName = String.format(DeviceLoginProfileConstant.PAYLOAD_UUID_NAME_FORMAT, deviceId,
                DeviceLoginProfileConstant.PROFILE_IDENTIFIER);
        NSDictionary profile = new NSDictionary();
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, EnrollmentProfileConstant.PROFILE_TYPE);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER, DeviceLoginProfileConstant.PROFILE_IDENTIFIER);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID,
                UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString());
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                DeviceLoginProfileConstant.PROFILE_DISPLAY_NAME);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_DESCRIPTION,
                DeviceLoginProfileConstant.PROFILE_DESCRIPTION);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_SCOPE, EnrollmentProfileConstant.PROFILE_SCOPE);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_REMOVAL_DISALLOWED, true);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_CONTENT, payloads);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceLoginProfileHelperLogConstant.STEP_FINISHED,
                "buildProfileFrame");
        return profile;
    }
}
