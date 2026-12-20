package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * One enrolled Mac as another domain sees it when it keeps its own record of the organization's
 * hardware.
 *
 * Bigger picture:
 * The compliance asset inventory matches a Mac by its serial number and makes its owner the
 * asset's owner, so only these fields leave the device domain.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param serialNumber the Mac's serial number, stable for the life of the hardware
 * @param name         the name the Mac reports; null before its first inventory
 * @param model        the model the Mac reports; null before its first inventory
 * @param ownerUserId  the member an ADMIN assigned as the Mac's owner; null while none is assigned
 */
public record DeviceAssetEntry(String serialNumber, String name, String model, UUID ownerUserId) {
}
