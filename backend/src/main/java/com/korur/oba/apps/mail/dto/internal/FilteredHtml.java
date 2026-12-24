package com.korur.oba.apps.mail.dto.internal;

/**
 * The HTML of a mail after filtering.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param html             the HTML that is safe to show
 * @param hasBlockedImages whether pictures from other servers were left out
 */
public record FilteredHtml(String html, boolean hasBlockedImages) {
}
