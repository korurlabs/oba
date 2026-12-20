package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;

/**
 * Purpose:
 * The command a Mac receives in answer to its connect: its CommandUUID and its Command dictionary.
 *
 * Bigger picture:
 * The Command dictionary is the decrypted payload stored at queueing; it can carry a secret, such as
 * the current FileVault key of RotateFileVaultKey, so it is never logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param commandUuid  the CommandUUID the Mac answers with
 * @param requestType  the kind of command, for logs
 * @param commandPlist the Command dictionary as an XML property list, in clear
 */
public record DeviceCommandDelivery(UUID commandUuid, DeviceCommandRequestType requestType,
        String commandPlist) {
}
