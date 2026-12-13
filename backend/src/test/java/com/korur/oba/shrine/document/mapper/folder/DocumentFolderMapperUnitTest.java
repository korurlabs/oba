package com.korur.oba.shrine.document.mapper.folder;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Proves that the folder mapper carries every field into the response, for a list and for one
 * folder, keeps the given order, counts a folder without documents as zero and shows the last
 * editor by name, by email or by id alone.
 *
 * Bigger picture:
 * The folder rows, the breadcrumb and the folder picker all show these responses, and the editors
 * must be read in one lookup per list, never once per folder.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@ExtendWith(MockitoExtension.class)
class DocumentFolderMapperUnitTest {

    @Mock
    private UserQueryService userQueryService;

    private DocumentFolderMapper mapper;

    /**
     * Purpose:
     * Builds the mapper with a mocked user lookup and a real logging service.
     *
     * Bigger picture:
     * The mocked lookup lets each test choose which editors exist and check how often they are
     * read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() {
        mapper = new DocumentFolderMapper(userQueryService, new LoggingService());
    }

    /**
     * Purpose:
     * Builds a folder with an id, as one read from the database.
     *
     * Bigger picture:
     * Keeps each test to the fields it checks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param name      the folder name
     * @param parentId  the folder above it, or null for the root
     * @param editorId  the user who created and changed it last
     * @param updatedAt when it was changed last
     * @return the folder
     */
    private DocumentFolder folder(String name, UUID parentId, UUID editorId, Instant updatedAt) {
        DocumentFolder folder = DocumentFolder.builder()
                .organizationId(UUID.randomUUID())
                .parentId(parentId)
                .name(name)
                .createdById(editorId)
                .updatedById(editorId)
                .updatedAt(updatedAt)
                .build();
        folder.setId(UUID.randomUUID());
        return folder;
    }

    /**
     * Purpose:
     * Builds a user with a profile, as the user lookup returns one.
     *
     * Bigger picture:
     * Lets each test set the name parts that decide the display name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param id        the user id
     * @param email     the email, shown when the profile has no name
     * @param firstName the first name, or null
     * @param lastName  the last name, or null
     * @return the user
     */
    private User user(UUID id, String email, String firstName, String lastName) {
        User user = User.builder().email(email)
                .profile(UserProfile.builder().firstName(firstName).lastName(lastName).build()).build();
        user.setId(id);
        return user;
    }

    /**
     * Purpose:
     * Groups the tests of mapping a folder list to its responses.
     *
     * Bigger picture:
     * This is the only mapping the folder list endpoint uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Map folders to list responses")
    class ToListResponses {

        /**
         * Purpose:
         * Proves that the id, parent, name, document count, last editor and change time of a folder
         * all reach its response.
         *
         * Bigger picture:
         * A field lost in mapping would show a wrong or empty value in the library.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("Every field of a folder reaches its response")
        void folderWithCountAndEditor_mapsEveryField() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            Instant updatedAt = Instant.parse("2026-12-11T09:30:00Z");
            DocumentFolder folder = folder("Contracts", parentId, editorId, updatedAt);
            Map<UUID, Long> counts = new HashMap<>();
            counts.put(folder.getId(), 7L);
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", "Ada", "Lovelace")));

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(folder), counts);

            // Assert
            assertThat(responses).hasSize(1);
            DocumentFolderResponse response = responses.get(0);
            assertThat(response.id()).isEqualTo(folder.getId());
            assertThat(response.parentId()).isEqualTo(parentId);
            assertThat(response.name()).isEqualTo("Contracts");
            assertThat(response.documentCount()).isEqualTo(7L);
            assertThat(response.updatedAt()).isEqualTo(updatedAt);
            assertThat(response.updatedBy().id()).isEqualTo(editorId);
            assertThat(response.updatedBy().displayName()).isEqualTo("Ada Lovelace");
        }

        /**
         * Purpose:
         * Proves that a root folder keeps a null parent and that a folder missing from the counts
         * shows zero documents.
         *
         * Bigger picture:
         * The client places a folder without a parent at the root, and the count query returns no
         * row for an empty folder.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder at the root has no parent and a folder without documents counts zero")
        void rootFolderWithoutDocuments_hasNullParentAndZeroCount() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder folder = folder("Root folder", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", "Ada", "Lovelace")));

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(folder),
                    new HashMap<UUID, Long>());

            // Assert
            assertThat(responses.get(0).parentId()).isNull();
            assertThat(responses.get(0).documentCount()).isZero();
        }

        /**
         * Purpose:
         * Proves that the responses keep the order of the given folders.
         *
         * Bigger picture:
         * The repository sorts the folders by name, and the mapper must not undo that order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("The response order is the order of the given folders")
        void severalFolders_keepsTheGivenOrder() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder first = folder("A", null, editorId, Instant.now());
            DocumentFolder second = folder("B", null, editorId, Instant.now());
            DocumentFolder third = folder("C", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", "Ada", "Lovelace")));

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(first, second, third),
                    new HashMap<UUID, Long>());

            // Assert
            List<String> names = new ArrayList<>();
            for (DocumentFolderResponse response : responses) {
                names.add(response.name());
            }
            assertThat(names).containsExactly("A", "B", "C");
        }

        /**
         * Purpose:
         * Proves that the editors of all folders are read in one lookup that names each editor
         * once.
         *
         * Bigger picture:
         * A lookup per folder would slow down a large library with one query per row.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("The editors of all folders are read in one lookup, each editor once")
        void severalFoldersOfTheSameEditor_looksUpEditorsOnce() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            UUID otherEditorId = UUID.randomUUID();
            DocumentFolder first = folder("A", null, editorId, Instant.now());
            DocumentFolder second = folder("B", null, editorId, Instant.now());
            DocumentFolder third = folder("C", null, otherEditorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList())).thenReturn(List.of(
                    user(editorId, "ada@example.com", "Ada", "Lovelace"),
                    user(otherEditorId, "alan@example.com", "Alan", "Turing")));

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(first, second, third),
                    new HashMap<UUID, Long>());

            // Assert
            verify(userQueryService, times(1)).getUserEntitiesByIds(List.of(editorId, otherEditorId));
            assertThat(responses.get(2).updatedBy().displayName()).isEqualTo("Alan Turing");
        }

        /**
         * Purpose:
         * Proves that an editor whose profile has no name is shown by email.
         *
         * Bigger picture:
         * Every editor shown in the library needs a readable label, even without a name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("An editor without a name is shown by email")
        void editorWithoutName_showsEmail() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder folder = folder("A", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "nameless@example.com", null, "  ")));

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(folder),
                    new HashMap<UUID, Long>());

            // Assert
            assertThat(responses.get(0).updatedBy().displayName()).isEqualTo("nameless@example.com");
        }

        /**
         * Purpose:
         * Proves that an editor with only a first name is shown by that name, trimmed, without a
         * trailing separator.
         *
         * Bigger picture:
         * The display name must read cleanly when one name part is missing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("An editor with only a first name is shown by that name")
        void editorWithFirstNameOnly_showsFirstName() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder folder = folder("A", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", " Ada ", null)));

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(folder),
                    new HashMap<UUID, Long>());

            // Assert
            assertThat(responses.get(0).updatedBy().displayName()).isEqualTo("Ada");
        }

        /**
         * Purpose:
         * Proves that an editor who no longer exists keeps the id and has no display name.
         *
         * Bigger picture:
         * A deleted user must not break the folder list or be shown under a wrong name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("An editor who no longer exists keeps the id and has no display name")
        void editorNotFound_keepsIdWithoutName() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder folder = folder("A", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList())).thenReturn(List.of());

            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(folder),
                    new HashMap<UUID, Long>());

            // Assert
            assertThat(responses.get(0).updatedBy().id()).isEqualTo(editorId);
            assertThat(responses.get(0).updatedBy().displayName()).isNull();
        }

        /**
         * Purpose:
         * Proves that an empty folder list gives no responses and no user lookup.
         *
         * Bigger picture:
         * An organization without folders must not pay for a lookup that can find nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("No folders give no responses and no user lookup")
        void noFolders_returnsEmptyWithoutLookup() {
            // Act
            List<DocumentFolderResponse> responses = mapper.toListResponses(List.of(), new HashMap<UUID, Long>());

            // Assert
            assertThat(responses).isEmpty();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * Groups the tests of mapping one folder to its response.
     *
     * Bigger picture:
     * A create or rename answers with this response, so it must match a row of the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Map one folder to its response")
    class ToResponse {

        /**
         * Purpose:
         * Proves that every field of the folder and the given document count reach the response.
         *
         * Bigger picture:
         * The client replaces the folder row with this response, so no field may be lost.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("Every field and the given document count reach the response")
        void savedFolder_mapsEveryFieldAndTheCount() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            Instant updatedAt = Instant.parse("2026-12-11T10:00:00Z");
            DocumentFolder folder = folder("Contracts", parentId, editorId, updatedAt);
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", "Ada", "Lovelace")));

            // Act
            DocumentFolderResponse response = mapper.toResponse(folder, 4L);

            // Assert
            assertThat(response.id()).isEqualTo(folder.getId());
            assertThat(response.parentId()).isEqualTo(parentId);
            assertThat(response.name()).isEqualTo("Contracts");
            assertThat(response.documentCount()).isEqualTo(4L);
            assertThat(response.updatedAt()).isEqualTo(updatedAt);
            assertThat(response.updatedBy().id()).isEqualTo(editorId);
            assertThat(response.updatedBy().displayName()).isEqualTo("Ada Lovelace");
        }

        /**
         * Purpose:
         * Proves that a new folder at the root has no parent and a count of zero.
         *
         * Bigger picture:
         * The client places a folder without a parent at the top of the library tree.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A new folder at the root has no parent and counts zero")
        void newRootFolder_hasNullParentAndZeroCount() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder folder = folder("Archive", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", "Ada", "Lovelace")));

            // Act
            DocumentFolderResponse response = mapper.toResponse(folder, 0L);

            // Assert
            assertThat(response.parentId()).isNull();
            assertThat(response.documentCount()).isZero();
        }

        /**
         * Purpose:
         * Proves that the last editor is looked up once and shown by email when the profile has no
         * name.
         *
         * Bigger picture:
         * One folder must show its editor as the list does, without extra user lookups.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("The last editor is looked up once, and shown by email when the profile has no name")
        void editorWithoutName_isShownByEmail() {
            // Arrange
            UUID editorId = UUID.randomUUID();
            DocumentFolder folder = folder("Archive", null, editorId, Instant.now());
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(user(editorId, "ada@example.com", null, null)));

            // Act
            DocumentFolderResponse response = mapper.toResponse(folder, 1L);

            // Assert
            assertThat(response.updatedBy().displayName()).isEqualTo("ada@example.com");
            verify(userQueryService, times(1)).getUserEntitiesByIds(anyList());
        }
    }
}
