package com.korur.oba.connect.apple.mdm.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.security.SecureRandom;

// 4. Internal
import com.korur.oba.connect.apple.mdm.constant.helper.DeviceActionCommandBuilderLogConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Builds the Command dictionaries of the DeviceLock and EraseDevice MDM commands, and the six-digit PIN
 * they carry.
 *
 * Bigger picture:
 * The PIN unlocks a locked Mac, and on an Intel Mac without a T2 chip it also unlocks the Mac after an
 * erase, so it comes from {@link SecureRandom} and is never chosen by a person. The message an OWNER
 * types is free text, so the dictionary is written by the plist library, which escapes it, and never
 * by string formatting. Neither the PIN nor the message is logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class DeviceActionCommandBuilder {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceActionCommandBuilder.class);

    // Apple's DeviceLock and EraseDevice take a PIN of exactly six digits.
    public static final int PIN_LENGTH = 6;
    private static final int PIN_DIGIT_BOUND = 10;

    private static final String KEY_REQUEST_TYPE = "RequestType";
    private static final String KEY_PIN = "PIN";
    private static final String KEY_MESSAGE = "Message";
    private static final String REQUEST_TYPE_DEVICE_LOCK = "DeviceLock";
    private static final String REQUEST_TYPE_ERASE_DEVICE = "EraseDevice";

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
     * Builds the Command dictionary of a DeviceLock.
     *
     * @param pin     the six-digit PIN that unlocks the Mac
     * @param message the text shown on the locked screen, or null for none
     * @return the Command dictionary as an XML property list
     */
    public String buildDeviceLock(String pin, String message) {
        // Record what is built, without the PIN or the message.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.BUILDING_DEVICE_LOCK,
                message != null);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, REQUEST_TYPE_DEVICE_LOCK);
        command.put(KEY_PIN, pin);
        // The message is optional; Apple shows none when the key is left out.
        if (message != null) {
            command.put(KEY_MESSAGE, message);
        }
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.DEVICE_LOCK_BUILT);
        return commandPlist;
    }

    /**
     * Builds the Command dictionary of an EraseDevice.
     *
     * @param pin the six-digit PIN that unlocks an Intel Mac without a T2 chip after the erase; other
     *            Macs ignore it
     * @return the Command dictionary as an XML property list
     */
    public String buildEraseDevice(String pin) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceActionCommandBuilderLogConstant.BUILDING_ERASE_DEVICE);
        NSDictionary command = new NSDictionary();
        command.put(KEY_REQUEST_TYPE, REQUEST_TYPE_ERASE_DEVICE);
        command.put(KEY_PIN, pin);
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceActionCommandBuilderLogConstant.ERASE_DEVICE_BUILT);
        return commandPlist;
    }

    /**
     * Draws {@link #PIN_LENGTH} digits from the secure random source.
     */
    private String buildRandomDigits() {
        StringBuilder digits = new StringBuilder(PIN_LENGTH);
        for (int position = 0; position < PIN_LENGTH; position++) {
            digits.append(secureRandom.nextInt(PIN_DIGIT_BOUND));
        }
        return digits.toString();
    }
}
