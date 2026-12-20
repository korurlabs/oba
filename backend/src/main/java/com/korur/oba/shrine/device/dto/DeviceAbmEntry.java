package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.time.Instant;

/**
 * Purpose:
 * One Mac as the organization's Apple Business device list reports it, in the terms the device table
 * keeps.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param serialNumber the Mac's serial number
 * @param assignedAt   when Apple Business assigned the Mac to the MDM server
 * @param removedAt    when Apple Business removed the Mac from the MDM server; null while it is listed
 * @param profileUuid  the enrollment profile Apple reports for the Mac; null when none is assigned
 * @param listedAt     when the list named the Mac as listed; null for a removal
 */
public record DeviceAbmEntry(String serialNumber, Instant assignedAt, Instant removedAt, String profileUuid,
                             Instant listedAt) {
}
