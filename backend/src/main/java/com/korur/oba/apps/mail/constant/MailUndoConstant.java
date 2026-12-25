package com.korur.oba.apps.mail.constant;

/**
 * Why a record that undoes a change is refused. The texts are for developers: the user is told that the change can no
 * longer be undone.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailUndoConstant {

    private MailUndoConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String STATE_MISSING = "A mail can only be put back when the mail and its state are known";
    public static final String STATE_WRONG = "The ids and marks of a mail to put back have the form of real ones";
    public static final String RESTORES_WRONG = "An undo puts back one mail or a few";
    public static final String UNDO_MISSING = "A token has to hold an undo";
}
