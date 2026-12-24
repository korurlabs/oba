package com.korur.oba.apps.mail.dto.internal;

/**
 * What a mail says, ready to show.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param text             its plain text
 * @param html             its filtered HTML, or null for a mail of text only
 * @param hasBlockedImages whether pictures from other servers were left out
 * @param isCut            whether it is too long to show whole
 */
public record MailContent(String text, String html, boolean hasBlockedImages, boolean isCut) {

    /**
     * Leaves only the plain text, for a mail that could do harm.
     *
     * @return the content without its HTML
     */
    public MailContent toTextOnly() {
        return new MailContent(text, null, false, isCut);
    }
}
