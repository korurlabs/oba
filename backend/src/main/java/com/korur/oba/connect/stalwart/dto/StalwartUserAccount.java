package com.korur.oba.connect.stalwart.dto;

/**
 * A person's account as the mail server's administration sees it. It says nothing about the mail in it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id                the server's id
 * @param name              the part of its address before the @
 * @param hasOwnPermissions whether its permissions differ from those of its role
 * @param isBlocked         whether it lacks a right to sign in, get mail or send it
 */
public record StalwartUserAccount(String id, String name, boolean hasOwnPermissions, boolean isBlocked) {
}
