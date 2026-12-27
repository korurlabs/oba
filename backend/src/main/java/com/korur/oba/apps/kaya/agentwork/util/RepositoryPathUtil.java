package com.korur.oba.apps.kaya.agentwork.util;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;

/**
 * Purpose:
 * Judges paths inside a repository: whether a path is in normal form, and whether it lies in a folder.
 *
 * Bigger picture:
 * Paths are compared as text, so a path that climbs out of its folder or is spelled in a second way could
 * pass for one inside it. Such a path is never resolved: it belongs to no folder.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class RepositoryPathUtil {

    private RepositoryPathUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Whether a path names a file or directory inside the repository in normal form: relative, with "/" as
     * separator and without an empty, "." or ".." segment. One trailing slash marks a directory.
     *
     * @param path the path, or null
     * @return true when the path is in normal form; false otherwise, also for null
     */
    public static boolean isRepositoryPath(String path) {
        // A path that is missing, too long or starts outside the repository is refused whatever its segments are.
        boolean relative = isRelativePath(path);
        // One trailing slash only marks a directory, so it is no part of the names.
        String pathWithoutTrailingSlash = removeTrailingSlash(path);
        // A hidden character or a segment that names nothing would spell the same place in a second way.
        return isRelativeWithNamedSegments(relative, pathWithoutTrailingSlash);
    }

    /**
     * Whether a path lies strictly below a folder. Whole segments are compared and case counts, so
     * "apps/website" is not inside "apps/web", and neither is the folder itself.
     *
     * @param path   the path, or null
     * @param folder the folder, with or without a trailing slash, or null
     * @return true when both are in normal form and the path is below the folder; false otherwise
     */
    public static boolean isInsideFolder(String path, String folder) {
        // Only two paths in normal form can be compared as text; any other could climb out of the folder.
        boolean comparable = isEachInNormalForm(path, folder);
        // A trailing slash only marks a directory, so it makes no difference to the comparison.
        String comparedPath = removeTrailingSlash(path);
        String comparedFolder = removeTrailingSlash(folder);
        // The folder itself is not below it, and neither is a folder whose name only starts the same.
        return isBelowFolder(comparable, comparedPath, comparedFolder);
    }

    /**
     * Whether a path is a folder itself or lies below it, compared as in {@link #isInsideFolder}.
     *
     * @param path   the path, or null
     * @param folder the folder, with or without a trailing slash, or null
     * @return true when both are in normal form and the path is the folder or below it; false otherwise
     */
    public static boolean isFolderOrInside(String path, String folder) {
        // Only two paths in normal form can be compared as text; any other could climb out of the folder.
        boolean comparable = isEachInNormalForm(path, folder);
        // A trailing slash only marks a directory, so it makes no difference to the comparison.
        String comparedPath = removeTrailingSlash(path);
        String comparedFolder = removeTrailingSlash(folder);
        // The folder itself counts here, but still not a folder whose name only starts the same.
        return isSameOrBelowFolder(comparable, comparedPath, comparedFolder);
    }

    private static boolean isRelativePath(String path) {
        return path != null
                && !path.isBlank()
                && path.length() <= AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH
                && !path.startsWith(AgentRunConstant.PATH_SEPARATOR)
                && path.indexOf('\\') < 0;
    }

    private static boolean isRelativeWithNamedSegments(boolean relative, String path) {
        // A path that is not relative is refused already, and a missing one has nothing to read.
        if (!relative) {
            return false;
        }
        // Look at every character, because a hidden one does not show to the person who reads the path.
        for (int index = 0; index < path.length(); index++) {
            // One control character is enough to refuse the path.
            if (Character.isISOControl(path.charAt(index))) {
                return false;
            }
        }
        // Look at every segment; the limit of -1 keeps empty ones at the end, so a second trailing slash is refused.
        for (String segment : path.split(AgentRunConstant.PATH_SEPARATOR, -1)) {
            // An empty, "." or ".." segment names nothing itself and could lead out of the folder it stands in.
            if (segment.isEmpty() || AgentRunConstant.FORBIDDEN_PATH_SEGMENTS.contains(segment)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEachInNormalForm(String path, String folder) {
        return isRepositoryPath(path) && isRepositoryPath(folder);
    }

    private static boolean isBelowFolder(boolean comparable, String path, String folder) {
        // The separator after the folder makes only whole segments match.
        return comparable && path.startsWith(folder + AgentRunConstant.PATH_SEPARATOR);
    }

    private static boolean isSameOrBelowFolder(boolean comparable, String path, String folder) {
        // The separator after both lets the folder itself match, and still only whole segments.
        return comparable
                && (path + AgentRunConstant.PATH_SEPARATOR).startsWith(folder + AgentRunConstant.PATH_SEPARATOR);
    }

    private static String removeTrailingSlash(String path) {
        // A missing path, or one without the slash that marks a directory, stays as it is.
        if (path == null || !path.endsWith(AgentRunConstant.PATH_SEPARATOR)) {
            return path;
        }
        return path.substring(0, path.length() - 1);
    }
}
