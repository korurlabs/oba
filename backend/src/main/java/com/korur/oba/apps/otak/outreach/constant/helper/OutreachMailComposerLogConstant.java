package com.korur.oba.apps.otak.outreach.constant.helper;

/**
 * Log messages of the helper that builds an outreach's mail for Microsoft Graph.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OutreachMailComposerLogConstant {

    private OutreachMailComposerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESOLVING_SENDER = "Resolving the Graph sender: mailSenderId={}, type={}";
    public static final String SENDER_RESOLVED = "Graph sender resolved: mailSenderId={}";
    public static final String COMPOSING_MAIL = "Composing the mail of outreach: id={}, mailId={}";
    public static final String MAIL_COMPOSED = "Mail of outreach composed: id={}, attachments={}, inlineImages={}";
}
