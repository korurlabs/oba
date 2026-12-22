package com.korur.oba.shrine.device.constant;

// 3. Java SDK
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * Purpose:
 * Holds the declarations that make every Mac of an organization install the required macOS version by its
 * deadline and report how far it got, and the reported update state the inventory keeps.
 *
 * Bigger picture:
 * The identifiers are fixed, so a repeated save of the same baseline finds and keeps the stored rows. The keys
 * and status item names are Apple's declarative management names and must match them exactly.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceUpdateDeclarationConstant {

    private DeviceUpdateDeclarationConstant() {
        // Private constructor to prevent instantiation
    }

    // The fixed identifiers of the three declarations, one row each per organization.
    public static final String ENFORCEMENT_IDENTIFIER = "com.korur.ulak.update.enforcement";
    public static final String STATUS_SUBSCRIPTIONS_IDENTIFIER = "com.korur.ulak.update.status-subscriptions";
    public static final String ACTIVATION_IDENTIFIER = "com.korur.ulak.update.activation";

    // Apple's types of the three declarations.
    public static final String ENFORCEMENT_TYPE = "com.apple.configuration.softwareupdate.enforcement.specific";
    public static final String STATUS_SUBSCRIPTIONS_TYPE = "com.apple.configuration.management.status-subscriptions";
    public static final String ACTIVATION_TYPE = "com.apple.activation.simple";

    // The keys of the enforcement payload.
    public static final String KEY_TARGET_OS_VERSION = "TargetOSVersion";
    public static final String KEY_TARGET_LOCAL_DATE_TIME = "TargetLocalDateTime";

    // A Mac reads the deadline as a time on its own clock, with no zone, in this form.
    public static final DateTimeFormatter TARGET_LOCAL_DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    // The deadline falls at the end of the working day on its last day, so a forced restart rarely
    // interrupts work.
    public static final LocalTime DEADLINE_TIME = LocalTime.of(18, 0);

    // The status items a Mac reports, by Apple's name; a Mac reports only the items it is subscribed to.
    public static final String STATUS_ITEM_INSTALL_STATE = "softwareupdate.install-state";
    public static final String STATUS_ITEM_PENDING_VERSION = "softwareupdate.pending-version";
    public static final String STATUS_ITEM_PENDING_OS_VERSION = "softwareupdate.pending-version.os-version";
    public static final String STATUS_ITEM_PENDING_BUILD_VERSION = "softwareupdate.pending-version.build-version";
    public static final String STATUS_ITEM_OS_VERSION = "device.operating-system.version";
    public static final String STATUS_ITEM_BUILD_VERSION = "device.operating-system.build-version";

    // The reported values the inventory keeps, by their dotted status path, each with the subscribed status
    // item that carries it. A Mac reports only the items that changed, so a value counts as reported only when
    // its own item is in the report.
    public static final Map<String, String> REPORTED_UPDATE_FIELD_ITEMS = Map.of(
            STATUS_ITEM_INSTALL_STATE, STATUS_ITEM_INSTALL_STATE,
            STATUS_ITEM_PENDING_OS_VERSION, STATUS_ITEM_PENDING_VERSION,
            STATUS_ITEM_PENDING_BUILD_VERSION, STATUS_ITEM_PENDING_VERSION,
            STATUS_ITEM_OS_VERSION, STATUS_ITEM_OS_VERSION,
            STATUS_ITEM_BUILD_VERSION, STATUS_ITEM_BUILD_VERSION);

    // A dotted status path becomes a JSON pointer into the nested report by these two separators.
    public static final char STATUS_PATH_SEPARATOR = '.';
    public static final char JSON_POINTER_SEPARATOR = '/';

    // The longest reported value kept; the update state and versions are short words and numbers.
    public static final int REPORTED_VALUE_MAX_LENGTH = 64;

    // The status subscriptions payload: the install state and pending version of an update, and the version the
    // Mac runs. A subscription names the item, so the pending version is subscribed to as a whole.
    public static final Map<String, Object> STATUS_SUBSCRIPTIONS_PAYLOAD = Map.of("StatusItems", List.of(
            Map.of("Name", STATUS_ITEM_INSTALL_STATE),
            Map.of("Name", STATUS_ITEM_PENDING_VERSION),
            Map.of("Name", STATUS_ITEM_OS_VERSION),
            Map.of("Name", STATUS_ITEM_BUILD_VERSION)));

    // The activation payload's key: a Mac applies a configuration only while an activation names it.
    public static final String KEY_STANDARD_CONFIGURATIONS = "StandardConfigurations";
}
