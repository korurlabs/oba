package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of the service that saves files of mails in Drive.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxDriveServiceLogConstant {

    private MailboxDriveServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FILE_SAVING = "Saving a file of mail {} in Drive";
    public static final String COPY_CREATING = "Creating a temporary file for a file of a mail";
    public static final String COPY_CREATED = "Created a temporary file for a file of a mail";
    public static final String FILE_COPYING = "Copying a file of a mail to the disk";
    public static final String FILE_COPIED = "Copied a file of a mail to the disk: size={}";
    public static final String COPY_DELETING = "Deleting the temporary file of a file of a mail";
    public static final String COPY_DELETED = "Deleted the temporary file of a file of a mail";
    public static final String FILE_SAVED = "Saved a file of mail {} in Drive as document {}";
}
