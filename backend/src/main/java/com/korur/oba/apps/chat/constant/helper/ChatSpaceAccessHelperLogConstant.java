package com.korur.oba.apps.chat.constant.helper;

/**
 * Purpose:
 * Log messages of the chat space access helper when it finds the owners and admins and when it
 * checks whether a user may read a space. Arguments are IDs, counts and flags only.
 *
 * Bigger picture:
 * Keeps the helper's log text in one place. Kept final with a private constructor to prevent
 * instantiation or extension.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class ChatSpaceAccessHelperLogConstant {

    private ChatSpaceAccessHelperLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String OWNERS_AND_ADMINS_FINDING = "Finding the owners and admins of organization {}";
    public static final String OWNERS_AND_ADMINS_FOUND = "Found the owners and admins of organization {}: people={}";
    public static final String SPACE_READ_CHECKING = "Checking whether user may read chat space {}: userId={}";
    public static final String SPACE_READ_CHECKED = "Checked whether user may read chat space {}: userId={}, allowed={}";
    public static final String OWNER_ADMIN_OR_READER_CHECKING = "Checking whether user is an owner, admin or reader of chat space {}: userId={}";
    public static final String OWNER_ADMIN_OR_READER_CHECKED = "Checked whether user is an owner, admin or reader of chat space {}: userId={}, ownerAdminOrReader={}";
}
