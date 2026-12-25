package com.korur.oba.connect.stalwart.dto;

/**
 * What the mail server did with the wish for a new folder. Both are null when another folder has the role already.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param folderId     the new folder, or null when the server did not create it
 * @param sameNameId   the folder that has the name already, or null
 */
public record StalwartNewFolder(String folderId, String sameNameId) {
}
