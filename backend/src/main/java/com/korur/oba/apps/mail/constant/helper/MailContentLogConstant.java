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

    public static final String SIZE_CHECKING = "Checking the size of mail {}";
    public static final String SIZE_CHECKED = "Checked the size of mail {}: bytes={}, readable={}";
    public static final String CONTENT_READING = "Reading what mail {} says: parts={}";
    public static final String CONTENT_READ = "Read what mail {} says: characters={}, html={}, cut={}";
    public static final String TAGS_COUNTING = "Counting the tags of HTML: characters={}";
    public static final String TAGS_COUNTED = "Counted the tags of HTML: tags={}, tooComplex={}";
    public static final String HTML_FILTERING = "Filtering HTML: characters={}, remoteImages={}";
    public static final String HTML_FILTERED = "Filtered HTML: shown={}, blockedImages={}";
    public static final String HTML_UNREADABLE = "The parser failed on HTML and it is not shown: length={}, error={}";
    public static final String HTML_UNSAFE = "The filtered HTML still holds something forbidden and is not shown";
    public static final String HTML_TOO_LONG = "The filtered HTML is too long and is not shown";
    public static final String HTML_WRITING = "Writing plain text as HTML: characters={}";
    public static final String HTML_WRITTEN = "Wrote plain text as HTML: characters={}";
    public static final String TEXT_TAKING = "Taking the text out of HTML: characters={}";
    public static final String TEXT_TAKEN = "Took the text out of HTML: characters={}";
}
