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

@ExtendWith(MockitoExtension.class)
class DocumentFolderMapperUnitTest {

    @Mock
    private UserQueryService userQueryService;

    private DocumentFolderMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new DocumentFolderMapper(userQueryService, new LoggingService());
    }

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

    private User user(UUID id, String email, String firstName, String lastName) {
        User user = User.builder().email(email)
                .profile(UserProfile.builder().firstName(firstName).lastName(lastName).build()).build();
        user.setId(id);
        return user;
    }

    @Nested
    @DisplayName("Map folders to list responses")
    class ToListResponses {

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

    @Nested
    @DisplayName("Map one folder to its response")
    class ToResponse {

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
