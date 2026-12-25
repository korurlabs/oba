package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of the service that changes mail. They name ids only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxChangeServiceLogConstant {

    private MailboxChangeServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MAIL_MOVING = "Moving mail {} to {}";
    public static final String MAIL_MOVED = "Moved mail {} to {}";
    public static final String MAIL_MARKING_READ = "Marking mail {} as read";
    public static final String MAIL_MARKED_READ = "Marked mail {} as read";
    public static final String CHANGE_UNDOING = "Undoing a change of mail";
    public static final String CHANGE_UNDONE = "Undid a change of {} mails";
    public static final String INVITATION_ANSWERING = "Answering the invitation in mail {}: {}";
    public static final String INVITATION_ANSWERED = "Answered the invitation in mail {}: {}";
}
