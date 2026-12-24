package com.korur.oba.connect.stalwart.dto;

/**
 * A person's account as the mail server's administration sees it. Of the mail in it, it only tells whether there is
 * any.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id                 the server's id
 * @param name              the part of its address before the @
 * @param hasOwnPermissions  whether its permissions differ from those of its role
 * @param isBlocked          whether signing in is taken away
 * @param hasContent         whether anything is kept in it
 */
public record StalwartUserAccount(String id, String name, boolean hasOwnPermissions, boolean isBlocked,
                                  boolean hasContent) {
}
