package com.korur.oba.apps.skills.validation.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Where a delivered symlink ends once every delivered link on its way is followed.
 *
 * @param path the repository-relative path it ends at; null when it leaves the repository or loops
 * @param loop whether it passes more links than a chain may have, which a file system reports as a loop
 */
public record SymlinkResolutionInternal(
        String path,
        boolean loop
) {

    public static SymlinkResolutionInternal of(String path) {
        return new SymlinkResolutionInternal(path, false);
    }

    public static SymlinkResolutionInternal outsideRepository() {
        return new SymlinkResolutionInternal(null, false);
    }

    public static SymlinkResolutionInternal looping() {
        return new SymlinkResolutionInternal(null, true);
    }

    /** Whether it leaves the repository; a loop is reported as one, not as this. */
    public boolean outside() {
        return path == null && !loop;
    }
}
