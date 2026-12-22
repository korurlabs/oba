package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceDeclaration;

/**
 * Purpose:
 * An organization's declarations together with the sync tokens computed from exactly these rows.
 *
 * Bigger picture:
 * The declaration-items answer carries the declarations token of the list it sends, so the two travel as
 * one value and a Mac never receives a token of another read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param declarations the organization's declarations, in identifier order
 * @param syncTokens   the sync tokens of these declarations
 */
public record DeviceDeclarationSet(List<DeviceDeclaration> declarations, DeviceSyncTokens syncTokens) {
}
