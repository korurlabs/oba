package com.korur.oba.connect.stalwart.dto;

/**
 * A part of a mail: a piece of its text, or an attached file.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param partId the part's number within the mail, which its text is found by; null for a part that holds others
 * @param blobId the id its content is downloaded by
 * @param size   its size in bytes
 * @param name   the file name the sender gave it, or null
 * @param type   the content type the sender gave it, such as text/html
 */
public record StalwartEmailPart(String partId, String blobId, long size, String name, String type) {
}
