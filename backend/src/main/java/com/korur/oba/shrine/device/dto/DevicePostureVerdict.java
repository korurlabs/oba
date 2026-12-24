package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * The outcome of Cloudflare's posture check for one device: Cloudflare's device id, the Mac it matched and whether
 * it passes.
 *
 * Bigger picture:
 * The posture service decides it and the device mapper turns it into Cloudflare's answer, so the access decision
 * and the wire shape stay apart.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param cloudflareDeviceId Cloudflare's device id, which keys the answer
 * @param ulakDeviceId       the matched Mac's device ID; null when no Mac of the organization has the serial number
 * @param passing            whether the device passes Cloudflare's posture rule
 */
public record DevicePostureVerdict(String cloudflareDeviceId, UUID ulakDeviceId, boolean passing) {
}
