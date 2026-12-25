package com.korur.oba.connect.stalwart.dto;

/**
 * A sender or recipient of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param name  the name written beside the address, or null
 * @param email the address
 */
public record StalwartEmailAddress(String name, String email) {
}
