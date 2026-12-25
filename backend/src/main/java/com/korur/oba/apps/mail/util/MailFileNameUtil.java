package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.util.Objects;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * Makes the name and the type a sender gave a file safe to pass on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailFileNameUtil {

    private MailFileNameUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Cleans a file name.
     *
     * @param name the name the sender gave, or null
     * @return the name without path, control characters and characters that turn the reading direction, which make
     *         an exe look like a pdf; a plain name when nothing is left
     */
    public static String clean(String name) {
        // A file without a name still has to be called something
        String givenName = Objects.requireNonNullElse(name, "");
        // The sender's folders are nobody else's business, and could lead out of the folder it is saved in
        String fileName = givenName.substring(Math.max(givenName.lastIndexOf('/'), givenName.lastIndexOf('\\')) + 1);
        // A program must not look like a document
        String visibleName = removeHiddenCharacters(fileName);
        // A name no disk takes is shortened
        String shortName = shorten(visibleName.strip());
        // Something has to be left to call it by
        return selectName(shortName);
    }

    /**
     * Cleans the type of a file.
     *
     * @param type the type the sender gave, or null
     * @return the type, or that of an unknown file for anything that does not look like one
     */
    public static String cleanType(String type) {
        // It only chooses an icon, and must not carry anything else into a header
        return selectType(type);
    }

    private static String selectType(String type) {
        // The sender can write anything there
        if (type != null && MailboxConstant.CONTENT_TYPE.matcher(type).matches()) {
            return type;
        }
        return MailboxConstant.TYPE_UNKNOWN;
    }

    private static String removeHiddenCharacters(String fileName) {
        StringBuilder cleaned = new StringBuilder();
        // Keep what the reader can see
        for (char character : fileName.toCharArray()) {
            boolean isHidden = Character.isISOControl(character) || Character.getType(character) == Character.FORMAT;
            // Control characters, and those that turn the reading direction
            if (!isHidden) {
                cleaned.append(character);
            }
        }
        return cleaned.toString();
    }

    private static String shorten(String fileName) {
        // Most names fit
        if (fileName.length() <= MailboxConstant.FILE_NAME_MAX_LENGTH) {
            return fileName;
        }
        int lastDot = fileName.lastIndexOf('.');
        String extension = "";
        // The computer chooses the program to open the file with by what follows the last dot
        if (lastDot >= 0 && fileName.length() - lastDot <= MailboxConstant.FILE_EXTENSION_MAX_LENGTH) {
            extension = fileName.substring(lastDot);
        }
        return fileName.substring(0, MailboxConstant.FILE_NAME_MAX_LENGTH - extension.length()) + extension;
    }

    private static String selectName(String cleaned) {
        // Nothing is left of a name of hidden characters only
        if (cleaned.isBlank()) {
            return MailboxConstant.FILE_WITHOUT_NAME;
        }
        return cleaned;
    }
}
