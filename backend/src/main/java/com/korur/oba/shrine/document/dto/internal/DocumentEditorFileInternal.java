package com.korur.oba.shrine.document.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The stored file of a document as the Euro Office editor server downloads it, read by
 * {@link com.korur.oba.shrine.document.service.document.DocumentQueryService#readFileForEditor}.
 *
 * @param contentType the media type derived from the file name's extension
 * @param content     the bytes of the stored file
 */
public record DocumentEditorFileInternal(String contentType, byte[] content) {
}
