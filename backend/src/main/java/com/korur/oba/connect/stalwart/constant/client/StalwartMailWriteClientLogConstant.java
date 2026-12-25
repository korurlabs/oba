package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of changing mail on Stalwart. They name ids and the server's error types only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartMailWriteClientLogConstant {

    private StalwartMailWriteClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MAIL_UPDATING = "Changing mail {} of mailbox {}";
    public static final String MAIL_UPDATED = "Changed mail {}: found={}";
    public static final String FOLDER_CREATING = "Creating the folder {} in mailbox {}";
    public static final String FOLDER_CREATED = "Created the folder {} in mailbox {}: id={}";
    public static final String FOLDER_REFUSED =
            "Created no folder {} in mailbox {}, its name or role is taken: folder of the same name={}";
    public static final String ROLE_ASSIGNING = "Giving the role {} to folder {} of mailbox {}";
    public static final String ROLE_ASSIGNED = "Gave the role {} to folder {} of mailbox {}";
    public static final String CHANGE_REFUSED = "Stalwart refused or did not confirm a change in mailbox {}: type={}";
}
