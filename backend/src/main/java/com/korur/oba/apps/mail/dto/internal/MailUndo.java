package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailUndoConstant;
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * What undoes a change of mail. The web app keeps it as a token and sends it back, so Oba stores nothing. The token
 * is not signed: undoing runs with the user's own sign-in, so a forged one can do only what its user can do anyway.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param submissionId  the sending to cancel first, or null when nothing was sent
 * @param earlierAnswer the answer to give an event again, or null when none was given
 * @param restores      the mails to put back, in order; only an answer can be without one, when its mail was not marked
 */
public record MailUndo(String submissionId, EventAnswer earlierAnswer, List<MailRestore> restores) {

    // A change touches a few mails at most.
    private static final int MAX_RESTORES = 4;

    public MailUndo {
        boolean isEmpty = restores == null || (restores.isEmpty() && earlierAnswer == null);
        // Nothing to undo, or more than any change does
        if (isEmpty || restores.size() > MAX_RESTORES) {
            throw new IllegalArgumentException(MailUndoConstant.RESTORES_WRONG);
        }
        // The copy refuses an empty place in the list, which only a forged token has
        restores = List.copyOf(restores);
        // Only a mail that was sent has one, and the token could name anything
        if (submissionId != null && !MailboxConstant.SERVER_ID.matcher(submissionId).matches()) {
            throw new IllegalArgumentException(MailUndoConstant.STATE_WRONG);
        }
    }
}
