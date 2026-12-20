package com.korur.oba.shrine.device.dto;

/**
 * Purpose:
 * What a Mac reported about itself in its answer to DeviceInformation.
 *
 * Bigger picture:
 * The Mac controls every value, so each may be null when the Mac left it out, and a value longer than
 * its device column keeps the stored one rather than being cut. The serial number is the identity the
 * Mac attested at enrollment and is never replaced by a report.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param serialNumber the SerialNumber the Mac reported, or null
 * @param udid         the UDID, or null
 * @param model        the Model, such as Mac14,2, or null
 * @param osVersion    the OSVersion, such as 15.2, or null
 * @param osBuild      the BuildVersion, such as 24C101, or null
 * @param deviceName   the DeviceName, or null
 */
public record DeviceInformationReport(String serialNumber, String udid, String model, String osVersion,
        String osBuild, String deviceName) {
}
