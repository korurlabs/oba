package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.io.InputStream;

/**
 * A file of a mail on its way to the user. Whoever takes it closes the content.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param name    its cleaned name
 * @param size    its size in bytes
 * @param content its bytes, still arriving from the mail server
 */
public record MailFile(String name, long size, InputStream content) {
}
