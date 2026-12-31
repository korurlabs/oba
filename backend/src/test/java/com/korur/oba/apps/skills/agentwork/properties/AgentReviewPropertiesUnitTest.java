package com.korur.oba.apps.skills.agentwork.properties;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.dto.internal.AgentReviewRepositoryInternal;

/**
 * Purpose:
 * Pins how the review list is read: which entries name a whole repository or one folder of it, and which stop
 * the start.
 *
 * Bigger picture:
 * A folder that is misread would let the reviewer agent decide about files nobody gave it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@DisplayName("Which repositories the reviewer agent may review")
class AgentReviewPropertiesUnitTest {

    private static final String REPOSITORIES_SETTING = AgentReviewConstant.PROPERTIES_PREFIX + ".repositories";
    private static final String REPOSITORY = "korurlabs/oba";
    private static final String FOLDER_REPOSITORY = "korurlabs/example";
    private static final String FOLDER_ENTRY = "korurlabs/example:apps/web";

    /** The properties as the start of the application reads them from these settings. */
    private static AgentReviewProperties bind(Map<String, String> settings) {
        return new Binder(new MapConfigurationPropertySource(settings))
                .bind(AgentReviewConstant.PROPERTIES_PREFIX, AgentReviewProperties.class).get();
    }

    /** The properties as the start reads them when only the review list is set, its entries separated by commas. */
    private static AgentReviewProperties bindRepositories(String repositories) {
        return bind(Map.of(REPOSITORIES_SETTING, repositories));
    }

    @Nested
    @DisplayName("Reading the review list")
    class SetRepositories {

        @Test
        @DisplayName("A blank setting, as in every installation that does not set it, lists no repository")
        void blankSetting_listsNone() {
            // Act: the start reads the default of application.properties.
            AgentReviewProperties properties = bindRepositories("");

            // Assert: nothing is listed.
            assertThat(properties.getRepositories()).isEmpty();
            assertThat(properties.findListedRepository(REPOSITORY)).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({"korurlabs/example:apps/web, apps/web", "' korurlabs/example : apps/web ', apps/web",
                "korurlabs/example:apps/web/, apps/web", "korurlabs/example:.github, .github",
                "korurlabs/example:docs/release notes, docs/release notes", "korurlabs/example:docs:old, docs:old"})
        @DisplayName("The text after the first colon is the folder, without spaces around it or one trailing slash")
        void entryWithFolder_isReadAsRepositoryAndFolder(String entry, String folder) {
            // Act: the start reads the entry beside one for a whole repository.
            AgentReviewProperties properties = bindRepositories(REPOSITORY + "," + entry);

            // Assert: one entry is limited to its folder, the other is the whole repository.
            assertThat(properties.findListedRepository(FOLDER_REPOSITORY))
                    .contains(new AgentReviewRepositoryInternal(FOLDER_REPOSITORY, folder));
            assertThat(properties.findListedRepository(REPOSITORY))
                    .contains(new AgentReviewRepositoryInternal(REPOSITORY, null));
        }

        @ParameterizedTest
        @ValueSource(strings = {":apps/web", "korurlabs:apps/web", "korurlabs/:apps/web", "/example:apps/web",
                "korurlabs/example/more:apps/web", "-korurlabs/example:apps/web", "korurlabs/exam ple:apps/web",
                "https://github.com/korurlabs/example", "korurlabs/example:", "korurlabs/example:  ",
                "korurlabs/example:/", "korurlabs/example:/apps/web", "korurlabs/example:apps\\web",
                "korurlabs/example:apps\tweb", "korurlabs/example:apps//web", "korurlabs/example:apps/web//",
                "korurlabs/example:.", "korurlabs/example:apps/./web", "korurlabs/example:..",
                "korurlabs/example:apps/../api"})
        @DisplayName("An entry with a colon but no readable repository or folder is refused and named")
        void unreadableFolderEntry_isRefused(String entry) {
            // Act and Assert: the entry is refused, never read as the whole repository.
            assertThatThrownBy(() -> new AgentReviewProperties().setRepositories(List.of(entry)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(AgentReviewConstant.FOLDER_ENTRY_INVALID.formatted(entry));
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "korurlabs/example:apps/web,KorurLabs/Example          | korurlabs/example",
                "KorurLabs/Example,korurlabs/example:apps/web          | korurlabs/example",
                "korurlabs/example:apps/web,KorurLabs/Example:apps/api | korurlabs/example",
                "korurlabs/example:apps/web,korurlabs/example:apps/web | korurlabs/example"})
        @DisplayName("A repository listed twice, in any case, stops the start when one of its entries has a folder")
        void repositoryRepeatedWithFolder_stopsTheStart(String repositories, String repeatedRepository) {
            // Act and Assert: it would be open which part of the repository the agent may review.
            assertThatThrownBy(() -> bindRepositories(repositories))
                    .hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .hasRootCauseMessage(AgentReviewConstant.FOLDER_REPOSITORY_REPEATED.formatted(repeatedRepository));
        }

        @ParameterizedTest
        @ValueSource(strings = {"KorurLabs/Oba,korurlabs/oba", "korurlabs,korurlabs/exam ple,KorurLabs/Oba"})
        @DisplayName("Without a folder entry, a repeated repository and one that is none are accepted, and the first "
                + "entry of a repository counts")
        void repeatedOrNoRepositoryWithoutFolder_isAccepted(String repositories) {
            // Act: the start reads the list.
            AgentReviewProperties properties = bindRepositories(repositories);

            // Assert: the repository is found as its first entry spells it.
            assertThat(properties.findListedRepository(REPOSITORY))
                    .contains(new AgentReviewRepositoryInternal("KorurLabs/Oba", null));
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "korurlabs/example:docs,old           | old",
                "korurlabs/example:docs,old/no tes    | old/no tes",
                "korurlabs/example:docs,old/notes/new | old/notes/new",
                "korurlabs,korurlabs/example:docs     | korurlabs"})
        @DisplayName("Beside a folder entry, one that is no repository stops the start, as a comma in a folder name "
                + "leaves it")
        void noRepositoryBesideFolder_stopsTheStart(String repositories, String refusedEntry) {
            // Act and Assert: the folder before the comma could be another one than was meant.
            assertThatThrownBy(() -> bindRepositories(repositories))
                    .hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .hasRootCauseMessage(AgentReviewConstant.ENTRY_BESIDE_FOLDER_INVALID.formatted(refusedEntry));
        }

        @ParameterizedTest
        @ValueSource(strings = {REPOSITORY, FOLDER_ENTRY})
        @DisplayName("Blank and missing entries are skipped, also beside a folder entry")
        void blankAndMissingEntries_areSkipped(String entry) {
            // Arrange: a list with a missing, an empty and a blank entry around a real one.
            AgentReviewProperties properties = new AgentReviewProperties();
            List<String> repositories = Arrays.asList(null, "", "  ", entry, null);

            // Act: the list is set.
            properties.setRepositories(repositories);

            // Assert: the real entry is found, and no name matches a blank one.
            assertThat(properties.findListedRepository(entry.split(":")[0])).isPresent();
            assertThat(properties.findListedRepository(" ")).isEmpty();
        }

        @Test
        @DisplayName("A missing list lists no repository, also when one was listed before")
        void missingList_listsNone() {
            // Arrange: a repository is listed.
            AgentReviewProperties properties = bindRepositories(REPOSITORY);

            // Act: the list is taken away.
            properties.setRepositories(null);

            // Assert: the list is missing, and the repository is no longer found.
            assertThat(properties.getRepositories()).isNull();
            assertThat(properties.findListedRepository(REPOSITORY)).isEmpty();
        }

        @Test
        @DisplayName("The list is given back as it was set, so it can be saved and restored")
        void listAsSet_canBeSavedAndRestored() {
            // Arrange: a list with spaces and a trailing slash, saved before another one replaces it.
            AgentReviewProperties properties = new AgentReviewProperties();
            properties.setRepositories(List.of(" KorurLabs/Oba ", " korurlabs/example : apps/web/ "));
            List<String> savedRepositories = properties.getRepositories();
            properties.setRepositories(List.of("korurlabs/other"));

            // Act: the saved list is restored.
            properties.setRepositories(savedRepositories);

            // Assert: the entries are unchanged and are found again, and the other one is gone.
            assertThat(properties.getRepositories())
                    .containsExactly(" KorurLabs/Oba ", " korurlabs/example : apps/web/ ");
            assertThat(properties.findListedRepository(FOLDER_REPOSITORY))
                    .contains(new AgentReviewRepositoryInternal(FOLDER_REPOSITORY, "apps/web"));
            assertThat(properties.findListedRepository("korurlabs/other")).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"korurlabs/example,korurlabs/other:..", "korurlabs/example,korurlabs/example:apps/web",
                "korurlabs/example:apps/web,old"})
        @DisplayName("A refused list changes nothing: the list before it still counts")
        void refusedList_keepsTheListBefore(String refusedRepositories) {
            // Arrange: a repository is listed.
            AgentReviewProperties properties = new AgentReviewProperties();
            List<String> repositoriesBefore = List.of(REPOSITORY);
            properties.setRepositories(repositoriesBefore);

            // Act: a list with a wrong entry is refused.
            assertThatThrownBy(() -> properties.setRepositories(List.of(refusedRepositories.split(","))))
                    .isInstanceOf(IllegalArgumentException.class);

            // Assert: the list and what is found in it are those from before.
            assertThat(properties.getRepositories()).isSameAs(repositoriesBefore);
            assertThat(properties.findListedRepository(REPOSITORY)).isPresent();
            assertThat(properties.findListedRepository(FOLDER_REPOSITORY)).isEmpty();
        }

        @Test
        @DisplayName("No other setting can list a repository past the checks")
        void settingNamedAsTheReadEntries_hasNoEffect() {
            // Act: the start reads a second setting, named as the field that holds the entries taken apart.
            AgentReviewProperties properties = bind(Map.of(REPOSITORIES_SETTING, REPOSITORY,
                    AgentReviewConstant.PROPERTIES_PREFIX + ".listed-repositories[0].full-name", FOLDER_REPOSITORY));

            // Assert: only the review list counts.
            assertThat(properties.findListedRepository(REPOSITORY)).isPresent();
            assertThat(properties.findListedRepository(FOLDER_REPOSITORY)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding the entry of a repository")
    class FindListedRepository {

        @ParameterizedTest
        @ValueSource(strings = {"korurlabs/example", "KORURLABS/Example", " korurlabs/example "})
        @DisplayName("A listed repository is found in any case and comes back as the list spells it")
        void listedInAnyCase_isFoundAsTheListSpellsIt(String repository) {
            // Arrange: a folder of the repository is listed.
            AgentReviewProperties properties = bindRepositories("KorurLabs/Example:apps/web");

            // Act and Assert: the entry is found with the list's spelling and its folder.
            assertThat(properties.findListedRepository(repository))
                    .contains(new AgentReviewRepositoryInternal("KorurLabs/Example", "apps/web"));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"korurlabs/other", "korurlabs/example-two", "korurlabs/example:apps/web", ""})
        @DisplayName("A repository that is not listed, or none at all, has no entry")
        void notListedOrMissing_hasNoEntry(String repository) {
            // Arrange: a folder of another repository is listed.
            AgentReviewProperties properties = bindRepositories(FOLDER_ENTRY);

            // Act and Assert: nothing is found.
            assertThat(properties.findListedRepository(repository)).isEmpty();
        }
    }
}
