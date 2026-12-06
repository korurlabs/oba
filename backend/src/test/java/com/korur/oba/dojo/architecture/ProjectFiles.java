package com.korur.oba.dojo.architecture;

// 3. Java SDK
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

/**
 * Lists the files of a source or resource tree for the architecture tests, in a fixed order so
 * that a failure names the same files in the same order on every machine.
 */
final class ProjectFiles {

    private ProjectFiles() {
    }

    /** Every regular file under the root, in any sub-directory, sorted by path. */
    static List<Path> findFilesUnder(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                // Directories and links are walked through; only plain files are listed.
                if (attributes.isRegularFile()) {
                    files.add(file);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        files.sort(null);
        return files;
    }
}
