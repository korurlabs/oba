package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;

/**
 * Purpose:
 * One check-in message of a managed Mac, read from its property list; a value the message does not
 * carry is null.
 *
 * Bigger picture:
 * The push token and push magic are secrets of the Mac, and the serial number and status report identify
 * it, so toString names only the message type and its two flags: a log line or an exception message that
 * formats the record never prints them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @param messageType           the kind of message
 * @param topic                 the APNs topic the Mac names, on Authenticate and TokenUpdate
 * @param serialNumber          the serial number, on Authenticate
 * @param udid                  the UDID, on Authenticate
 * @param model                 the model identifier, on Authenticate
 * @param osVersion             the macOS version, on Authenticate
 * @param osBuild               the macOS build, on Authenticate
 * @param deviceName            the name of the Mac, on Authenticate
 * @param pushToken             the APNs device token in lowercase hex, on TokenUpdate
 * @param pushMagic             the push magic, on TokenUpdate
 * @param awaitingConfiguration whether the Mac waits in Setup Assistant, on TokenUpdate
 * @param userChannel           whether the message names a user (UserID or UserShortName), which Ulak never serves
 * @param endpoint              the declarative management endpoint the Mac asks for, on DeclarativeManagement
 * @param statusReport          the JSON status report, on DeclarativeManagement to the status endpoint
 */
public record DeviceCheckInMessage(DeviceCheckInMessageType messageType, String topic, String serialNumber,
        String udid, String model, String osVersion, String osBuild, String deviceName, String pushToken,
        String pushMagic, boolean awaitingConfiguration, boolean userChannel, String endpoint,
        String statusReport) {

    @Override
    public String toString() {
        return "DeviceCheckInMessage[messageType=" + messageType + ", awaitingConfiguration="
                + awaitingConfiguration + ", userChannel=" + userChannel + "]";
    }
}
