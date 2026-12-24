package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;

/**
 * Purpose:
 * One connect message of a managed Mac, read from its property list; a value the message does not
 * carry is null.
 *
 * Bigger picture:
 * A command result can hold secrets of the Mac, such as the escrowed FileVault key of SecurityInfo, so
 * the record is never logged whole; only the status and the CommandUUID are written to logs, and the
 * result is stored only encrypted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param status      the reported status
 * @param commandUuid the CommandUUID the status reports on; null on Idle, or when the Mac sent none or one
 *                    that is no UUID, which no command of Ulak has
 * @param resultPlist the whole message as XML, kept as the result of an Acknowledged; null otherwise
 * @param errorChain  the ErrorChain as an XML property list, on Error and CommandFormatError; null when absent
 */
public record DeviceConnectMessage(DeviceConnectStatus status, UUID commandUuid, String resultPlist,
        String errorChain) {
}
