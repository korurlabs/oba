package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.time.Instant;

/**
 * Purpose:
 * The sync tokens of an organization's declarations: the token a Mac compares with the one it holds, and
 * when the declarations last changed.
 *
 * Bigger picture:
 * The tokens endpoint and the DeclarativeManagement command carry the same values, so a Mac told about a
 * change by either one fetches the same declaration list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param declarationsToken changes whenever a declaration is added, removed or gets a new server token
 * @param timestamp         when a declaration last changed; the epoch when the organization has none
 */
public record DeviceSyncTokens(String declarationsToken, Instant timestamp) {
}
