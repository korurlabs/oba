package com.korur.oba.apps.mail.helper;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * Makes the name a sender gave a file safe to show and to save under.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailFileNameHelper {

    private MailFileNameHelper() {
        throw new UnsupportedOperationException("Helper class should not be instantiated");
    }

    /**
     * Cleans a file name.
     *
     * @param name the name the sender gave, or null
     * @return the name without path, control characters and characters that turn the reading direction, which make
     *         an exe look like a pdf; a plain name when nothing is left
     */
    public static String clean(String name) {
        if (name == null) {
            return MailboxConstant.FILE_WITHOUT_NAME;
        }
        String fileName = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        StringBuilder cleaned = new StringBuilder();
        for (char character : fileName.toCharArray()) {
            boolean isHidden = Character.isISOControl(character) || Character.getType(character) == Character.FORMAT;
            if (!isHidden && cleaned.length() < MailboxConstant.FILE_NAME_MAX_LENGTH) {
                cleaned.append(character);
            }
        }
        if (cleaned.toString().isBlank()) {
            return MailboxConstant.FILE_WITHOUT_NAME;
        }
        return cleaned.toString().strip();
    }
}
