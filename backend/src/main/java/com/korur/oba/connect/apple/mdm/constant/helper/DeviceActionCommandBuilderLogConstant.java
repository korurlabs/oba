package com.korur.oba.connect.apple.mdm.constant.helper;

/**
 * Log messages of the device command builder. They name the command and its profile, never the
 * PIN, the message shown on the Mac or a FileVault recovery key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceActionCommandBuilderLogConstant {

    private DeviceActionCommandBuilderLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String GENERATING_PIN = "Generating a device PIN";
    public static final String PIN_GENERATED = "Generated a device PIN of {} digits";
    public static final String BUILDING_DEVICE_LOCK = "Building a DeviceLock command: hasMessage={}";
    public static final String DEVICE_LOCK_BUILT = "Built a DeviceLock command";
    public static final String ADDING_LOCK_SCREEN_MESSAGE = "Adding the lock-screen message: present={}";
    public static final String LOCK_SCREEN_MESSAGE_ADDED = "Lock-screen message step finished: added={}";
    public static final String DRAWING_DIGITS = "Drawing {} random digits";
    public static final String DIGITS_DRAWN = "Drew {} random digits";
    public static final String BUILDING_ERASE_DEVICE = "Building an EraseDevice command";
    public static final String ERASE_DEVICE_BUILT = "Built an EraseDevice command";
    public static final String BUILDING_REMOVE_PROFILE = "Building a RemoveProfile command: profileIdentifier={}";
    public static final String REMOVE_PROFILE_BUILT = "Built a RemoveProfile command";
    public static final String BUILDING_ROTATE_FILEVAULT_KEY = "Building a RotateFileVaultKey command";
    public static final String ROTATE_FILEVAULT_KEY_BUILT = "Built a RotateFileVaultKey command";
    public static final String BUILDING_DECLARATIVE_MANAGEMENT = "Building a DeclarativeManagement command";
    public static final String DECLARATIVE_MANAGEMENT_BUILT = "Built a DeclarativeManagement command";
}
