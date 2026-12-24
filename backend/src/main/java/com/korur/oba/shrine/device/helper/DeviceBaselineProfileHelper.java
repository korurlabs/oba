package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineProfileConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceWarpProfileConstant;
import com.korur.oba.shrine.device.constant.helper.DeviceBaselineProfileHelperLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Builds the firewall, passcode and FileVault profiles of an organization's Macs from its effective device
 * baseline, the FileVault escrow profile from its escrow certificate, and the Cloudflare WARP profile from its
 * Cloudflare team, as unsigned XML property lists.
 *
 * Bigger picture:
 * Every UUID in a profile is derived from the organization and a fixed identifier, so the same baseline
 * always gives the same bytes and its stored version is kept. A baseline that turns the firewall off gives
 * the firewall profile without its payload: installing it ends Ulak's enforcement and never turns the
 * firewall off; the same holds for FileVault. The passcode profile has no switch, because the baseline always
 * sets a screen lock and a password length. The escrow payload sits in a profile of its own that no baseline
 * strips, so a Mac keeps escrowing its recovery key to Ulak whatever the baseline says about FileVault.
 * The WARP profile shares the same profile frame, so it is built here too, though no baseline value shapes it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class DeviceBaselineProfileHelper {

    // Tags every log line of this helper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineProfileHelper.class);

    // Records each build by the baseline values it used.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds the firewall profile: the application firewall on, in stealth mode, when the baseline enforces it.
     *
     * Bigger picture:
     * Stealth mode keeps the Mac from answering probes such as ping, while signed apps still accept
     * connections. Incoming connections are not all blocked, so file sharing and similar services a person
     * turns on keep working.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs receive the profile
     * @param baseline       the organization's effective baseline
     * @return the profile as an XML property list, unsigned
     */
    public String buildFirewallProfile(UUID organizationId, DeviceBaselineEntry baseline) {
        // Record whether the baseline enforces the firewall.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.BUILDING_FIREWALL_PROFILE, baseline.firewallEnabled());
        // The firewall payload when the baseline enforces the firewall, none when it does not.
        NSArray payloads = buildFirewallPayloads(organizationId, baseline.firewallEnabled());
        // Wrap the payloads in the profile the Mac installs under its fixed identifier.
        String profile = buildProfile(organizationId, DeviceConstant.BASELINE_FIREWALL_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.FIREWALL_PROFILE_DISPLAY_NAME,
                DeviceBaselineProfileConstant.FIREWALL_PROFILE_DESCRIPTION, payloads);
        // Record how many payloads the profile carries.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.FIREWALL_PROFILE_BUILT, payloads.count());
        return profile;
    }

    /**
     * Purpose:
     * Builds the passcode profile: a password is required, at least as long as the baseline asks, and the
     * screen locks after the baseline's idle time.
     *
     * Bigger picture:
     * macOS counts the idle time in whole minutes, so the baseline's seconds are rounded down: the screen
     * locks no later than the baseline asks. The baseline's bounds start at 60 seconds, so the idle time is
     * never zero. Apple's minLength accepts at most 16 characters, while the baseline allows up to 64, so a
     * longer length is asked for through the policy's regular expression.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs receive the profile
     * @param baseline       the organization's effective baseline
     * @return the profile as an XML property list, unsigned
     */
    public String buildPasscodeProfile(UUID organizationId, DeviceBaselineEntry baseline) {
        // Record the baseline values the profile is built from.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.BUILDING_PASSCODE_PROFILE, baseline.screenLockSeconds(),
                baseline.minimumPasswordLength());
        // Whole minutes, rounded down, so the screen never locks later than the baseline asks.
        int screenLockMinutes = baseline.screenLockSeconds() / DeviceBaselineProfileConstant.SECONDS_PER_MINUTE;
        // The password rules and the screen lock in one payload.
        NSDictionary passcodePayload = buildPasscodePayload(organizationId, baseline.minimumPasswordLength(),
                screenLockMinutes);
        // Wrap the payload in the profile the Mac installs under its fixed identifier.
        String profile = buildProfile(organizationId, DeviceConstant.BASELINE_PASSCODE_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.PASSCODE_PROFILE_DISPLAY_NAME,
                DeviceBaselineProfileConstant.PASSCODE_PROFILE_DESCRIPTION, new NSArray(passcodePayload));
        // Record the idle minutes the Macs receive.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.PASSCODE_PROFILE_BUILT, screenLockMinutes);
        return profile;
    }

    /**
     * Purpose:
     * Builds the FileVault profile: FileVault turns on at the next login when the baseline requires it.
     *
     * Bigger picture:
     * The Mac asks the person for their password at login and cannot skip the prompt, because a profile sent
     * by MDM carries no password of its own. A personal recovery key is created and never shown to the person,
     * since it is escrowed to Ulak through the escrow profile. A baseline that does not require FileVault gets
     * the profile without its payload: installing it ends Ulak's enforcement and never turns FileVault off.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs receive the profile
     * @param baseline       the organization's effective baseline
     * @return the profile as an XML property list, unsigned
     */
    public String buildFileVaultProfile(UUID organizationId, DeviceBaselineEntry baseline) {
        // Record whether the baseline requires FileVault.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.BUILDING_FILEVAULT_PROFILE, baseline.fileVaultRequired());
        // The FileVault payload when the baseline requires FileVault, none when it does not.
        NSArray payloads = buildFileVaultPayloads(organizationId, baseline.fileVaultRequired());
        // Wrap the payloads in the profile the Mac installs under its fixed identifier.
        String profile = buildProfile(organizationId, DeviceConstant.BASELINE_FILEVAULT_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.FILEVAULT_PROFILE_DISPLAY_NAME,
                DeviceBaselineProfileConstant.FILEVAULT_PROFILE_DESCRIPTION, payloads);
        // Record how many payloads the profile carries.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.FILEVAULT_PROFILE_BUILT, payloads.count());
        return profile;
    }

    /**
     * Purpose:
     * Builds the FileVault escrow profile: the organization's escrow certificate and the escrow payload that
     * names it, so the Mac encrypts its personal recovery key to that certificate.
     *
     * Bigger picture:
     * The Mac stores the encrypted key and returns it in its security report, where only the organization's
     * escrow key opens it. macOS escrows the key FileVault creates after this profile is installed, so the
     * profile does not depend on the baseline and is never stripped. The certificate carries no private key
     * and is not a trusted root.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId    the organization whose Macs receive the profile
     * @param escrowCertificate the DER of the organization's FileVault escrow certificate
     * @return the profile as an XML property list, unsigned
     */
    public String buildFileVaultEscrowProfile(UUID organizationId, byte[] escrowCertificate) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.BUILDING_FILEVAULT_ESCROW_PROFILE);
        // The same organization always gets the same certificate UUID, which the escrow payload names.
        String certificateUuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT,
                organizationId, DeviceBaselineProfileConstant.ESCROW_CERTIFICATE_PAYLOAD_IDENTIFIER);
        String certificatePayloadUuid =
                UUID.nameUUIDFromBytes(certificateUuidName.getBytes(StandardCharsets.UTF_8)).toString();
        // The certificate payload the Mac encrypts its recovery key to.
        NSDictionary certificatePayload = buildEscrowCertificatePayload(certificatePayloadUuid, escrowCertificate);
        // The escrow payload, pointing at the certificate payload of the same profile.
        NSDictionary escrowPayload = buildEscrowPayload(organizationId, certificatePayloadUuid);
        NSArray payloads = new NSArray(certificatePayload, escrowPayload);
        // Wrap both in the profile the Mac installs under its fixed identifier.
        String profile = buildProfile(organizationId, DeviceConstant.BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.FILEVAULT_ESCROW_PROFILE_DISPLAY_NAME,
                DeviceBaselineProfileConstant.FILEVAULT_ESCROW_PROFILE_DESCRIPTION, payloads);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.FILEVAULT_ESCROW_PROFILE_BUILT, payloads.count());
        return profile;
    }

    /**
     * Purpose:
     * Builds the Cloudflare WARP profile: the client registers with the organization's Zero Trust team, turns
     * itself back on a minute after the person switches it off, and sends traffic and DNS through Cloudflare.
     *
     * Bigger picture:
     * The team name comes from the organization's Cloudflare connection, so each organization's Macs join its
     * own team. The profile holds no service token: each person enrolls the client with their own login, so a
     * profile copied off a Mac lets no one into the team.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs receive the profile
     * @param teamName       the Zero Trust team name of the organization's Cloudflare connection, such as korur
     * @return the profile as an XML property list, unsigned
     */
    public String buildWarpProfile(UUID organizationId, String teamName) {
        // Record the start; the team identifies the organization's Cloudflare account and is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.BUILDING_WARP_PROFILE);
        // The WARP settings the client reads at launch.
        NSDictionary warpPayload = buildWarpPayload(organizationId, teamName);
        // Wrap the payload in the profile the Mac installs under its fixed identifier.
        String profile = buildProfile(organizationId, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceWarpProfileConstant.WARP_PROFILE_DISPLAY_NAME,
                DeviceWarpProfileConstant.WARP_PROFILE_DESCRIPTION, new NSArray(warpPayload));
        // Record that the profile is built.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceBaselineProfileHelperLogConstant.WARP_PROFILE_BUILT);
        return profile;
    }

    // The FileVault payload, on at the next login with a hidden personal recovery key, or no payload at all
    // when the baseline does not require FileVault.
    private NSArray buildFileVaultPayloads(UUID organizationId, boolean fileVaultRequired) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildFileVaultPayloads");
        // The same organization always gets the same UUID, so an unchanged baseline builds the same bytes.
        // The same organization always gets the same UUID, so an unchanged team builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceBaselineProfileConstant.FILEVAULT_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSArray payloads = new NSArray(0);
        // A baseline without FileVault gets no payload, so a setting that turns FileVault off is never sent.
        if (fileVaultRequired) {
            NSDictionary payload = new NSDictionary();
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE,
                    DeviceBaselineProfileConstant.FILEVAULT_PAYLOAD_TYPE);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                    DeviceBaselineProfileConstant.FILEVAULT_PAYLOAD_IDENTIFIER);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                    DeviceBaselineProfileConstant.FILEVAULT_PAYLOAD_DISPLAY_NAME);
            payload.put(DeviceBaselineProfileConstant.KEY_ENABLE, DeviceBaselineProfileConstant.FILEVAULT_ENABLE_ON);
            payload.put(DeviceBaselineProfileConstant.KEY_DEFER, true);
            payload.put(DeviceBaselineProfileConstant.KEY_DEFER_FORCE_AT_USER_LOGIN_MAX_BYPASS_ATTEMPTS,
                    DeviceBaselineProfileConstant.FILEVAULT_MAX_BYPASS_ATTEMPTS);
            payload.put(DeviceBaselineProfileConstant.KEY_USE_RECOVERY_KEY, true);
            payload.put(DeviceBaselineProfileConstant.KEY_SHOW_RECOVERY_KEY, false);
            payloads = new NSArray(payload);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildFileVaultPayloads");
        return payloads;
    }

    // The escrow certificate as a PKCS #1 certificate payload, without a private key.
    private NSDictionary buildEscrowCertificatePayload(String payloadUuid, byte[] escrowCertificate) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildEscrowCertificatePayload");
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE,
                DeviceBaselineProfileConstant.ESCROW_CERTIFICATE_PAYLOAD_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                DeviceBaselineProfileConstant.ESCROW_CERTIFICATE_PAYLOAD_IDENTIFIER);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                DeviceBaselineProfileConstant.ESCROW_CERTIFICATE_PAYLOAD_DISPLAY_NAME);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_CONTENT, new NSData(escrowCertificate));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildEscrowCertificatePayload");
        return payload;
    }

    // The escrow payload: where the key goes, as the person sees it, and which certificate encrypts it.
    private NSDictionary buildEscrowPayload(UUID organizationId, String certificatePayloadUuid) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildEscrowPayload");
        // The same organization always gets the same UUID, so an unchanged certificate builds the same bytes.
        // The same organization always gets the same UUID, so an unchanged team builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceBaselineProfileConstant.ESCROW_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, DeviceBaselineProfileConstant.ESCROW_PAYLOAD_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                DeviceBaselineProfileConstant.ESCROW_PAYLOAD_IDENTIFIER);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                DeviceBaselineProfileConstant.ESCROW_PAYLOAD_DISPLAY_NAME);
        payload.put(DeviceBaselineProfileConstant.KEY_LOCATION, DeviceBaselineProfileConstant.ESCROW_LOCATION);
        payload.put(DeviceBaselineProfileConstant.KEY_ENCRYPT_CERT_PAYLOAD_UUID, certificatePayloadUuid);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildEscrowPayload");
        return payload;
    }

    // The firewall payload, on and in stealth mode, or no payload at all when the baseline does not enforce it.
    private NSArray buildFirewallPayloads(UUID organizationId, boolean firewallEnabled) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildFirewallPayloads");
        // The same organization always gets the same UUID, so an unchanged baseline builds the same bytes.
        // The same organization always gets the same UUID, so an unchanged team builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSArray payloads = new NSArray(0);
        // A baseline without the firewall gets no payload, so a setting that turns the firewall off is never sent.
        if (firewallEnabled) {
            NSDictionary payload = new NSDictionary();
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE,
                    DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_TYPE);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION,
                    EnrollmentProfileConstant.PAYLOAD_VERSION);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                    DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_IDENTIFIER);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
            payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                    DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_DISPLAY_NAME);
            payload.put(DeviceBaselineProfileConstant.KEY_ENABLE_FIREWALL, true);
            payload.put(DeviceBaselineProfileConstant.KEY_ENABLE_STEALTH_MODE, true);
            payload.put(DeviceBaselineProfileConstant.KEY_BLOCK_ALL_INCOMING, false);
            payloads = new NSArray(payload);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildFirewallPayloads");
        return payloads;
    }

    // The password policy: a password is required, with the minimum length and the idle minutes before the lock.
    // macOS 14 and later enforce a length above Apple's minLength limit through the regular expression.
    private NSDictionary buildPasscodePayload(UUID organizationId, int minimumPasswordLength,
            int screenLockMinutes) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildPasscodePayload");
        // The same organization always gets the same UUID, so an unchanged baseline builds the same bytes.
        // The same organization always gets the same UUID, so an unchanged team builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_IDENTIFIER);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_DISPLAY_NAME);
        payload.put(DeviceBaselineProfileConstant.KEY_FORCE_PIN, true);
        // Apple's minLength stops at its limit, so a longer baseline length sends the limit here.
        payload.put(DeviceBaselineProfileConstant.KEY_MIN_LENGTH,
                Math.min(minimumPasswordLength, DeviceConstant.PASSWORD_POLICY_MAX_MIN_LENGTH));
        // A length above the limit is enforced by a regular expression that asks for the full length.
        if (minimumPasswordLength > DeviceConstant.PASSWORD_POLICY_MAX_MIN_LENGTH) {
            NSDictionary description = new NSDictionary();
            description.put(DeviceBaselineProfileConstant.KEY_DEFAULT_LANGUAGE,
                    String.format(DeviceBaselineProfileConstant.PASSWORD_LENGTH_DESCRIPTION_FORMAT,
                            minimumPasswordLength));
            NSDictionary customRegex = new NSDictionary();
            customRegex.put(DeviceBaselineProfileConstant.KEY_PASSWORD_CONTENT_REGEX,
                    String.format(DeviceBaselineProfileConstant.PASSWORD_LENGTH_REGEX_FORMAT, minimumPasswordLength));
            customRegex.put(DeviceBaselineProfileConstant.KEY_PASSWORD_CONTENT_DESCRIPTION, description);
            payload.put(DeviceBaselineProfileConstant.KEY_CUSTOM_REGEX, customRegex);
        }
        payload.put(DeviceBaselineProfileConstant.KEY_MAX_INACTIVITY, screenLockMinutes);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildPasscodePayload");
        return payload;
    }

    // The profile around the payloads; the user may not remove it, so its settings stay on the Mac.
    private String buildProfile(UUID organizationId, String identifier, String displayName, String description,
            NSArray payloads) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildProfile");
        // The same organization always gets the same UUID, so an unchanged baseline builds the same bytes.
        // The same organization always gets the same UUID, so an unchanged team builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                identifier);
        String profileUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSDictionary profile = new NSDictionary();
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, EnrollmentProfileConstant.PROFILE_TYPE);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER, identifier);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, profileUuid);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME, displayName);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_DESCRIPTION, description);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_SCOPE, EnrollmentProfileConstant.PROFILE_SCOPE);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_REMOVAL_DISALLOWED, true);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_CONTENT, payloads);
        String profilePlist = profile.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildProfile");
        return profilePlist;
    }

    /**
     * Purpose:
     * Builds the WARP payload with the team name and the client's managed parameters.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs receive the payload
     * @param teamName       the Zero Trust team name, such as korur
     * @return the payload
     */
    private NSDictionary buildWarpPayload(UUID organizationId, String teamName) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildWarpPayload");
        // The same organization always gets the same UUID, so an unchanged team builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceWarpProfileConstant.WARP_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        // The frame every payload carries, then the managed parameters Cloudflare's client reads.
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, DeviceWarpProfileConstant.WARP_PAYLOAD_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                DeviceWarpProfileConstant.WARP_PAYLOAD_IDENTIFIER);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                DeviceWarpProfileConstant.WARP_PAYLOAD_DISPLAY_NAME);
        payload.put(DeviceWarpProfileConstant.KEY_ORGANIZATION, teamName);
        payload.put(DeviceWarpProfileConstant.KEY_AUTO_CONNECT, DeviceWarpProfileConstant.AUTO_CONNECT_MINUTES);
        payload.put(DeviceWarpProfileConstant.KEY_ONBOARDING, false);
        payload.put(DeviceWarpProfileConstant.KEY_SWITCH_LOCKED, false);
        payload.put(DeviceWarpProfileConstant.KEY_SERVICE_MODE, DeviceWarpProfileConstant.SERVICE_MODE_WARP);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildWarpPayload");
        return payload;
    }
}
