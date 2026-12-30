package com.korur.oba.apps.skills.agentwork.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Purpose:
 * Pins which paths are in normal form and which of them lie in a folder, so that no path outside a folder
 * passes for one inside it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@DisplayName("Judging paths inside a repository")
class RepositoryPathUtilUnitTest {

    private static final String FOLDER = "apps/web";

    @Nested
    @DisplayName("Asking whether a path is in normal form")
    class IsRepositoryPath {

        @ParameterizedTest
        @ValueSource(strings = {"README.md", "apps/web", "apps/web/", "apps/web/page.tsx", ".github/dependabot.yml",
                "docs/release notes.md", "docs/v1..v2.md", "docs/..."})
        @DisplayName("A relative path of named segments is in normal form, also with one trailing slash")
        void relativePathOfNamedSegments_isAccepted(String path) {
            // Act: the path is judged.
            boolean inNormalForm = RepositoryPathUtil.isRepositoryPath(path);

            // Assert: it names one place in the repository.
            assertThat(inNormalForm).isTrue();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "   ", "/", "/apps/web", "apps\\web", "apps/web\n", "apps/\u0000web",
                "apps/\u0085web", "apps//web", "apps/web//", ".", "./apps", "apps/./web", "apps/web/.", "..", "../apps",
                "apps/../web", "apps/web/..", "apps/web/../"})
        @DisplayName("A path that is missing, absolute, hides a character or has a segment that names nothing is "
                + "refused")
        void pathNotInNormalForm_isRefused(String path) {
            // Act: the path is judged.
            boolean inNormalForm = RepositoryPathUtil.isRepositoryPath(path);

            // Assert: it could spell a place in a second way, so it is refused.
            assertThat(inNormalForm).isFalse();
        }

        @Test
        @DisplayName("A path of the longest allowed length is accepted, and one character more is refused")
        void pathAtTheLengthLimit_isAcceptedAndOneLongerIsRefused() {
            // Arrange: a path of exactly the longest length, and the same path with one character more.
            String longestPath = "a".repeat(AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH);
            String tooLongPath = longestPath + "a";

            // Act: both paths are judged.
            boolean longestInNormalForm = RepositoryPathUtil.isRepositoryPath(longestPath);
            boolean tooLongInNormalForm = RepositoryPathUtil.isRepositoryPath(tooLongPath);

            // Assert: only the longer one is refused.
            assertThat(longestInNormalForm).isTrue();
            assertThat(tooLongInNormalForm).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a path lies strictly below a folder")
    class IsInsideFolder {

        @ParameterizedTest
        @CsvSource({"apps/web/page.tsx, apps/web", "apps/web/src/page.tsx, apps/web", "apps/web/src/, apps/web",
                "apps/web/page.tsx, apps/web/"})
        @DisplayName("A path below the folder is inside, with or without a trailing slash on either")
        void pathBelowTheFolder_isInside(String path, String folder) {
            // Act: the path is compared with the folder.
            boolean insideFolder = RepositoryPathUtil.isInsideFolder(path, folder);

            // Assert: it lies in the folder.
            assertThat(insideFolder).isTrue();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"apps/web", "apps/web/", "apps/website", "apps/website/page.tsx", "Apps/Web/page.tsx",
                "apps", "apps/", "apps/api/page.tsx", "other/apps/web/page.tsx", "apps/web/../api",
                "apps/web/./page.tsx", "apps/web//page.tsx", "/apps/web/page.tsx"})
        @DisplayName("The folder itself, a similar name, another case, a parent and a path that climbs out are outside")
        void pathNotBelowTheFolder_isOutside(String path) {
            // Act: the path is compared with the folder.
            boolean insideFolder = RepositoryPathUtil.isInsideFolder(path, FOLDER);

            // Assert: it does not lie in the folder.
            assertThat(insideFolder).isFalse();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "/", "apps/web/..", "apps/web//"})
        @DisplayName("A folder that is missing or not in normal form holds nothing")
        void folderNotInNormalForm_holdsNothing(String folder) {
            // Act: a path is compared with a folder that names no place.
            boolean insideFolder = RepositoryPathUtil.isInsideFolder("apps/web/page.tsx", folder);

            // Assert: nothing lies in it.
            assertThat(insideFolder).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a path is a folder or lies below it")
    class IsFolderOrInside {

        @ParameterizedTest
        @CsvSource({"apps/web, apps/web", "apps/web/, apps/web", "apps/web, apps/web/", "apps/web/page.tsx, apps/web",
                "apps/web/src/, apps/web/"})
        @DisplayName("The folder itself and a path below it count, with or without a trailing slash on either")
        void folderOrPathBelowIt_counts(String path, String folder) {
            // Act: the path is compared with the folder.
            boolean folderOrInside = RepositoryPathUtil.isFolderOrInside(path, folder);

            // Assert: it reaches no further than the folder.
            assertThat(folderOrInside).isTrue();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"apps/website", "apps/website/page.tsx", "Apps/Web", "apps", "apps/", "apps/api",
                "apps/web/../api", "apps/web/.", "apps/web//", "/apps/web"})
        @DisplayName("A similar name, another case, a parent and a path that climbs out do not count")
        void pathReachingOutsideTheFolder_doesNotCount(String path) {
            // Act: the path is compared with the folder.
            boolean folderOrInside = RepositoryPathUtil.isFolderOrInside(path, FOLDER);

            // Assert: it reaches outside the folder.
            assertThat(folderOrInside).isFalse();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "/", "apps/web/..", "apps/web//"})
        @DisplayName("A folder that is missing or not in normal form does not even count as itself")
        void folderNotInNormalForm_doesNotCountAsItself(String folder) {
            // Act: the folder is compared with itself.
            boolean folderOrInside = RepositoryPathUtil.isFolderOrInside(folder, folder);

            // Assert: it names no place, so nothing matches it.
            assertThat(folderOrInside).isFalse();
        }
    }
}
