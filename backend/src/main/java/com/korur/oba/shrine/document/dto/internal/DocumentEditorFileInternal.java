package com.korur.oba.shrine.document.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.io.InputStream;

// 4. Internal

/**
 * The stored file of a document as the Euro Office editor server downloads it, read by
 * {@link com.korur.oba.shrine.document.service.document.DocumentQueryService#readFileForEditor}.
 *
 * @param contentType   the media type derived from the file name's extension
 * @param contentLength the stored size of the file in bytes
 * @param content       the open stream of the stored file; whoever answers it closes it
 */
public record DocumentEditorFileInternal(String contentType, long contentLength, InputStream content) {
}
