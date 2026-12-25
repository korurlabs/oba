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
}
