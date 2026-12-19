package com.korur.oba.connect.eurooffice.dto;

// 3. Java SDK
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * An edited file fetched from the editor server, kept in a temporary file so a large document is never held
 * in memory. The caller stores it and then closes it, which deletes the temporary file.
 *
 * @param file the temporary file
 * @param size its size in bytes
 */
public record EuroOfficeEditedFile(Path file, long size) implements AutoCloseable {

    @Override
    public void close() throws IOException {
        Files.deleteIfExists(file);
    }
}
