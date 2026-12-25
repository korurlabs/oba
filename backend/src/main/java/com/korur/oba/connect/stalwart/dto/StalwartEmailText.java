package com.korur.oba.connect.stalwart.dto;

/**
 * The text of one part of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param value       the text, as the sender wrote it and unchecked
 * @param isTruncated whether the server cut it at the size asked for
 */
public record StalwartEmailText(String value, boolean isTruncated) {
}
