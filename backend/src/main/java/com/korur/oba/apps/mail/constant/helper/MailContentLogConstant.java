package com.korur.oba.apps.mail.constant.helper;

/**
 * Log messages of reading what a mail says.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailContentLogConstant {

    private MailContentLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String TAGS_COUNTING = "Counting the tags of HTML: characters={}";
    public static final String TAGS_COUNTED = "Counted the tags of HTML: tags={}, tooComplex={}";
    public static final String HTML_FILTERING = "Filtering HTML: characters={}, remoteImages={}";
    public static final String HTML_FILTERED = "Filtered HTML: characters={}, blockedImages={}";
    public static final String HTML_WRITING = "Writing plain text as HTML: characters={}";
    public static final String HTML_WRITTEN = "Wrote plain text as HTML: characters={}";
    public static final String TEXT_TAKING = "Taking the text out of HTML: characters={}";
    public static final String TEXT_TAKEN = "Took the text out of HTML: characters={}";
}
