package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;

/**
 * What undoes a change of mail. The web app keeps it as a token and sends it back, so Oba stores nothing. The token
 * is not signed: undoing runs with the user's own sign-in, so a forged one can do only what its user can do anyway.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param submissionId the sending to cancel first, or null when nothing was sent
 * @param restores     the mails to put back, in order
 */
public record MailUndo(String submissionId, List<MailRestore> restores) {

    // A change touches a few mails at most.
    private static final int MAX_RESTORES = 4;

    public MailUndo {
        if (restores == null || restores.size() > MAX_RESTORES) {
            throw new IllegalArgumentException("An undo puts back a few mails at most");
        }
        // The copy refuses an empty place in the list, which only a forged token has
        restores = List.copyOf(restores);
    }
}
