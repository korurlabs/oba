package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;

/**
 * Purpose:
 * The inventory commands Ulak queues for a Mac, how often, the fields of their answers that may be
 * stored in shrine.device_inventory, and the bounds a reported value must keep to be stored.
 *
 * Bigger picture:
 * A SecurityInfo answer carries secrets beside the security state: the escrowed FileVault recovery key
 * (FDE_PersonalRecoveryKeyCMS), the bootstrap token and the push and unlock tokens. Inventory stores an
 * allowlist of named fields and drops everything else before the insert, so a field Apple adds later
 * is never stored by accident, and the recovery key is stored only in shrine.device_filevault_keys
 * through DeviceFileVaultKeyService. A nested field is named by its path, parent first, joined by a dot.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceInventoryConstant {

    private DeviceInventoryConstant() {
        // Private constructor to prevent instantiation
    }

    // SecurityInfo fields the inventory keeps, by their stored names; Kazan's device rule and the device page
    // read them under these names.
    public static final String FIELD_FILEVAULT_ENABLED = "FDE_Enabled";
    public static final String FIELD_FIREWALL_ENABLED = "FirewallSettings.FirewallEnabled";
    public static final String FIELD_SYSTEM_INTEGRITY_PROTECTION_ENABLED = "SystemIntegrityProtectionEnabled";

    /** SecurityInfo fields Kazan's device rule reads: FileVault, firewall and System Integrity Protection. */
    public static final Set<String> SECURITY_INFO_ALLOWED_FIELDS = Set.of(
            FIELD_FILEVAULT_ENABLED,
            FIELD_FIREWALL_ENABLED,
            FIELD_SYSTEM_INTEGRITY_PROTECTION_ENABLED);

    // DeviceInformation fields the inventory keeps, by Apple's query name; they mirror the device row.
    public static final String FIELD_SERIAL_NUMBER = "SerialNumber";
    public static final String FIELD_UDID = "UDID";
    public static final String FIELD_MODEL = "Model";
    public static final String FIELD_OS_VERSION = "OSVersion";
    public static final String FIELD_BUILD_VERSION = "BuildVersion";
    public static final String FIELD_DEVICE_NAME = "DeviceName";

    // The longest value each device column holds; a longer reported value keeps the stored one.
    public static final int UDID_MAX_LENGTH = 64;
    public static final int MODEL_MAX_LENGTH = 100;
    public static final int OS_VERSION_MAX_LENGTH = 32;
    public static final int DEVICE_NAME_MAX_LENGTH = 255;

    // The longest text value kept from a SecurityInfo field; the allowlisted fields are flags and short states.
    public static final int SECURITY_VALUE_MAX_LENGTH = 255;

    // A Mac reports its inventory once a day, as Kazan's device rule reads it daily.
    public static final Duration INVENTORY_INTERVAL = Duration.ofHours(24);

    // The most Macs one scheduler run queues for; the hourly run reaches the rest in the next runs, so a
    // large fleet never holds the scheduler thread for long.
    public static final int INVENTORY_BATCH_SIZE = 200;

    // The inventory commands, in the order the Mac runs them; DeviceInformation sets the daily rhythm.
    public static final List<DeviceCommandRequestType> INVENTORY_REQUEST_TYPES =
            List.of(DeviceCommandRequestType.DEVICE_INFORMATION, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandRequestType.INSTALLED_APPLICATION_LIST, DeviceCommandRequestType.PROFILE_LIST);

    // DeviceInformation asks only for the fields the inventory keeps.
    public static final String DEVICE_INFORMATION_COMMAND = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>RequestType</key>
                <string>DeviceInformation</string>
                <key>Queries</key>
                <array>
                    <string>SerialNumber</string>
                    <string>UDID</string>
                    <string>Model</string>
                    <string>OSVersion</string>
                    <string>BuildVersion</string>
                    <string>DeviceName</string>
                </array>
            </dict>
            </plist>
            """;

    // SecurityInfo takes no parameters; the Mac answers with its whole security state.
    public static final String SECURITY_INFO_COMMAND = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>RequestType</key>
                <string>SecurityInfo</string>
            </dict>
            </plist>
            """;

    // InstalledApplicationList without options lists every app on the Mac, managed or not, which is what
    // an admin needs to see.
    public static final String INSTALLED_APPLICATION_LIST_COMMAND = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>RequestType</key>
                <string>InstalledApplicationList</string>
            </dict>
            </plist>
            """;

    // ProfileList without options lists every profile on the Mac, so a profile Ulak installed is found
    // however the Mac reports who manages it.
    public static final String PROFILE_LIST_COMMAND = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>RequestType</key>
                <string>ProfileList</string>
            </dict>
            </plist>
            """;

    // The Command dictionary of each inventory command.
    public static final Map<DeviceCommandRequestType, String> INVENTORY_COMMANDS = Map.of(
            DeviceCommandRequestType.DEVICE_INFORMATION, DEVICE_INFORMATION_COMMAND,
            DeviceCommandRequestType.SECURITY_INFO, SECURITY_INFO_COMMAND,
            DeviceCommandRequestType.INSTALLED_APPLICATION_LIST, INSTALLED_APPLICATION_LIST_COMMAND,
            DeviceCommandRequestType.PROFILE_LIST, PROFILE_LIST_COMMAND);

    // The ProfileList inventory keeps only the PayloadIdentifier of each listed profile, under this name: it
    // is all the comparison with the organization's profiles needs, and the answer's signer certificates and
    // payload content stay out of a table every device read returns.
    public static final String FIELD_PROFILE_IDENTIFIERS = "PayloadIdentifiers";

    // The longest identifier kept, the length of a device profile's identifier column; a longer one cannot
    // name a profile of the organization, so it is left out.
    public static final int PROFILE_IDENTIFIER_MAX_LENGTH = 255;

    // The most profile identifiers kept per Mac. A Mac holds a few dozen profiles; the cap bounds what one
    // crafted answer can write.
    public static final int PROFILES_MAX_COUNT = 500;

    // The longest value each installed app column holds; an app with a longer value is left out rather
    // than stored cut, so a stored name or version is always the one the Mac reported.
    public static final int APP_BUNDLE_ID_MAX_LENGTH = 255;
    public static final int APP_NAME_MAX_LENGTH = 255;
    public static final int APP_VERSION_MAX_LENGTH = 64;

    // The most apps stored per Mac. A Mac lists a few hundred; the cap bounds what one crafted answer can
    // write, and the apps past it are left out and logged.
    public static final int INSTALLED_APPS_MAX_COUNT = 5000;
}
