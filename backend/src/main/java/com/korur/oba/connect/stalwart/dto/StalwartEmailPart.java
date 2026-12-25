package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A part of a mail: a piece of its text, or an attached file.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param partId the part's number within the mail, which its text is found by; null for a part that holds others
 * @param blobId the id its content is downloaded by
 * @param size   its size in bytes; an answer without it is refused, because a missing size read as 0 would let a mail
 *               of any length pass the limit that protects the memory
 * @param name   the file name the sender gave it, or null
 * @param type   the content type the sender gave it, such as text/html
 */
public record StalwartEmailPart(String partId, String blobId, @JsonProperty(required = true) long size,
                                String name, String type) {
}
