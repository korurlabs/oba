package com.korur.oba.connect.apple.mdm.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.security.SecureRandom;

// 4. Internal
import com.korur.oba.connect.apple.mdm.constant.helper.DeviceActionCommandBuilderLogConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceProfileConstant;

/**
 * Purpose:
 * Builds the Command dictionaries of the DeviceLock and EraseDevice MDM commands, and the six-digit PIN
 * the Mac receives with them. It also builds the one RemoveProfile that a profile removal and a retirement send.
 *
 * Bigger picture:
 * The PIN unlocks a locked Mac, and on an Intel Mac without a T2 chip it also unlocks the Mac after an
 * erase, so it comes from {@link SecureRandom} and is never chosen by a person. It is kept in its own
 * encrypted column and joined to the Command dictionary only when the Mac fetches it, so the stored
 * payload never holds it. The message an OWNER types is free text, so the dictionary is written by the
 * plist library, which escapes it, and never by string formatting. Neither the PIN nor the message is logged.
 * A RotateFileVaultKey carries the Mac's current recovery key, so it is never logged either.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceActionCommandBuilder {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceActionCommandBuilder.class);

    // Apple's DeviceLock and EraseDevice take a PIN of exactly six digits.
    public static final int PIN_LENGTH = 6;
    private static final int PIN_DIGIT_BOUND = 10;

    private static final String KEY_REQUEST_TYPE = "RequestType";
    private static final String KEY_MESSAGE = "Message";
    private static final String REQUEST_TYPE_DEVICE_LOCK = "DeviceLock";
    private static final String REQUEST_TYPE_ERASE_DEVICE = "EraseDevice";
    private static final String REQUEST_TYPE_ROTATE_FILEVAULT_KEY = "RotateFileVaultKey";
    private static final String REQUEST_TYPE_DECLARATIVE_MANAGEMENT = "DeclarativeManagement";
    private static final String KEY_KEY_TYPE = "KeyType";
    private static final String KEY_FILEVAULT_UNLOCK = "FileVaultUnlock";
    private static final String KEY_PASSWORD = "Password";
    private static final String KEY_REPLY_ENCRYPTION_CERTIFICATE = "ReplyEncryptionCertificate";
    // Only the personal recovery key is escrowed; Ulak issues no institutional key.
    private static final String KEY_TYPE_PERSONAL = "personal";

    private final SecureRandom secureRandom = new SecureRandom();
    private final LoggingService loggingService;

    /**
     * Generates a fresh six-digit PIN for one lock or erase.
     *
     * @return the PIN; never logged
     */
    public String generatePin() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.GENERATING_PIN);
        // Every digit is drawn on its own, so leading zeros are as likely as any other digit.
        String pin = buildRandomDigits();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.PIN_GENERATED,
                PIN_LENGTH);
        return pin;
    }

    /**
     * Builds the Command dictionary of a DeviceLock, without its PIN.
     *
     * @param message the text shown on the locked screen, or null for none
     * @return the Command dictionary as an XML property list; the PIN is added at delivery from its own
     *         encrypted column, so the stored payload never holds it
     */
    public String buildDeviceLock(String message) {
        // Record what is built, without the message.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.BUILDING_DEVICE_LOCK,
                message != null);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, REQUEST_TYPE_DEVICE_LOCK);
        // The message is optional; Apple shows none when the key is left out.
        addLockScreenMessage(command, message);
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.DEVICE_LOCK_BUILT);
        return commandPlist;
    }

    /**
     * Builds the Command dictionary of an EraseDevice, without its PIN.
     *
     * @return the Command dictionary as an XML property list; the PIN, which unlocks an Intel Mac without
     *         a T2 chip after the erase, is added at delivery from its own encrypted column
     */
    public String buildEraseDevice() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.BUILDING_ERASE_DEVICE);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, REQUEST_TYPE_ERASE_DEVICE);
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.ERASE_DEVICE_BUILT);
        return commandPlist;
    }

    /**
     * Builds the Command dictionary of a DeclarativeManagement that makes the Mac synchronise its declarations.
     *
     * Bigger picture:
     * The command carries no Data, so the Mac fetches the current sync tokens itself when it runs the
     * command: a command that waited while the declarations changed again never points at old tokens.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @return the Command dictionary as an XML property list
     */
    public String buildDeclarativeManagement() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.BUILDING_DECLARATIVE_MANAGEMENT);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, REQUEST_TYPE_DECLARATIVE_MANAGEMENT);
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.DECLARATIVE_MANAGEMENT_BUILT);
        return commandPlist;
    }

    /**
     * Builds the Command dictionary of a RemoveProfile for the profile the Mac finds by its PayloadIdentifier.
     *
     * @param profileIdentifier the PayloadIdentifier of the profile to remove
     * @return the Command dictionary as an XML property list
     */
    public String buildRemoveProfile(String profileIdentifier) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.BUILDING_REMOVE_PROFILE, profileIdentifier);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, DeviceProfileConstant.REQUEST_TYPE_REMOVE_PROFILE);
        command.put(DeviceProfileConstant.KEY_IDENTIFIER, profileIdentifier);
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.REMOVE_PROFILE_BUILT);
        return commandPlist;
    }

    /**
     * Builds the Command dictionary of a RotateFileVaultKey that replaces the Mac's personal recovery key.
     *
     * Bigger picture:
     * The Mac proves it may change the key with the current one, and encrypts the new key to the
     * escrow certificate, so the new key comes back as CMS and never in plaintext. The dictionary holds
     * the current key, so the caller stores it only encrypted and it is never logged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param currentRecoveryKey the Mac's current personal recovery key, in clear
     * @param escrowCertificate  the DER of the organization's FileVault escrow certificate
     * @return the Command dictionary as an XML property list
     */
    public String buildRotateFileVaultKey(String currentRecoveryKey, byte[] escrowCertificate) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.BUILDING_ROTATE_FILEVAULT_KEY);
        // On an APFS volume the Mac accepts the current personal recovery key as the unlock password.
        NSDictionary fileVaultUnlock = new NSDictionary();
        fileVaultUnlock.put(KEY_PASSWORD, currentRecoveryKey);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, REQUEST_TYPE_ROTATE_FILEVAULT_KEY);
        command.put(KEY_KEY_TYPE, KEY_TYPE_PERSONAL);
        command.put(KEY_FILEVAULT_UNLOCK, fileVaultUnlock);
        // The new key returns encrypted to the escrow certificate, so only the escrow pair can open it.
        command.put(KEY_REPLY_ENCRYPTION_CERTIFICATE, new NSData(escrowCertificate));
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.ROTATE_FILEVAULT_KEY_BUILT);
        return commandPlist;
    }

    /**
     * Puts the lock-screen message into the command when the OWNER typed one; its text is never logged.
     */
    private void addLockScreenMessage(NSDictionary command, String message) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.ADDING_LOCK_SCREEN_MESSAGE, message != null);
        boolean messageAdded = false;
        if (message != null) {
            command.put(KEY_MESSAGE, message);
            messageAdded = true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.LOCK_SCREEN_MESSAGE_ADDED, messageAdded);
    }

    /**
     * Draws {@link #PIN_LENGTH} digits from the secure random source.
     */
    private String buildRandomDigits() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.DRAWING_DIGITS,
                PIN_LENGTH);
        StringBuilder digits = new StringBuilder(PIN_LENGTH);
        for (int position = 0; position < PIN_LENGTH; position++) {
            digits.append(secureRandom.nextInt(PIN_DIGIT_BOUND));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.DIGITS_DRAWN,
                digits.length());
        return digits.toString();
    }
}
