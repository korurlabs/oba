package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineProfileConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.helper.DeviceBaselineProfileHelperLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Builds the firewall and passcode profiles of an organization's Macs from its effective device baseline,
 * as unsigned XML property lists.
 *
 * Bigger picture:
 * Every UUID in a profile is derived from the organization and a fixed identifier, so the same baseline
 * always gives the same bytes and its stored version is kept. A baseline that turns the firewall off gives
 * the firewall profile without its payload: installing it ends Ulak's enforcement and never turns the
 * firewall off. The passcode profile has no switch, because the baseline always sets a screen lock and a
 * password length.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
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

    // The firewall payload, on and in stealth mode, or no payload at all when the baseline does not enforce it.
    private NSArray buildFirewallPayloads(UUID organizationId, boolean firewallEnabled) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildFirewallPayloads");
        // The same organization always gets the same UUID, so an unchanged baseline builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSArray payloads = new NSArray(0);
        // A baseline without the firewall gets no payload, so a setting that turns the firewall off is never sent.
        if (firewallEnabled) {
            NSDictionary payload = new NSDictionary();
            payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_TYPE,
                    DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_TYPE);
            payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_VERSION,
                    DeviceBaselineProfileConstant.PAYLOAD_VERSION);
            payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                    DeviceBaselineProfileConstant.FIREWALL_PAYLOAD_IDENTIFIER);
            payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
            payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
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
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_IDENTIFIER);
        String payloadUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSDictionary payload = new NSDictionary();
        payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_TYPE,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_TYPE);
        payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_VERSION, DeviceBaselineProfileConstant.PAYLOAD_VERSION);
        payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_IDENTIFIER,
                DeviceBaselineProfileConstant.PASSCODE_PAYLOAD_IDENTIFIER);
        payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_UUID, payloadUuid);
        payload.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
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

    // The profile around the payloads; the user may not remove it, so the baseline stays on the Mac.
    private String buildProfile(UUID organizationId, String identifier, String displayName, String description,
            NSArray payloads) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_STARTING,
                "buildProfile");
        // The same organization always gets the same UUID, so an unchanged baseline builds the same bytes.
        String uuidName = String.format(DeviceBaselineProfileConstant.PAYLOAD_UUID_NAME_FORMAT, organizationId,
                identifier);
        String profileUuid = UUID.nameUUIDFromBytes(uuidName.getBytes(StandardCharsets.UTF_8)).toString();
        NSDictionary profile = new NSDictionary();
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_TYPE, DeviceBaselineProfileConstant.PROFILE_TYPE);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_VERSION, DeviceBaselineProfileConstant.PAYLOAD_VERSION);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_IDENTIFIER, identifier);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_UUID, profileUuid);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_DISPLAY_NAME, displayName);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_DESCRIPTION, description);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_SCOPE, DeviceBaselineProfileConstant.PROFILE_SCOPE);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_REMOVAL_DISALLOWED, true);
        profile.put(DeviceBaselineProfileConstant.KEY_PAYLOAD_CONTENT, payloads);
        String profilePlist = profile.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineProfileHelperLogConstant.STEP_FINISHED,
                "buildProfile");
        return profilePlist;
    }
}
