package com.korur.oba.connect.stalwart.dto;

/**
 * A mailbox the signed-in user may open: their own, or one they share with a group.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id         Stalwart's id of the account
 * @param name       the account's name, which is its mail address
 * @param isPersonal whether it is the user's own
 */
public record StalwartAccount(String id, String name, boolean isPersonal) {
}
