package com.korur.oba.shrine.document.mapper.folder;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.constant.service.folder.DocumentFolderServiceLogConstant;
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentUserEmbeddedResponse;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Builds the responses of document folders. The last editor of every folder is read through
 * {@link UserQueryService} in one batch per list, never once per folder.
 *
 * Bigger picture:
 * Called only inside a transaction of
 * {@link com.korur.oba.shrine.document.service.folder.impl.DocumentFolderQueryServiceImpl}, so
 * the user lookup reads the same state as the folders.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@Component
@RequiredArgsConstructor
public class DocumentFolderMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentFolderMapper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps the folders of an organization to their responses, in the given order.
     *
     * Bigger picture:
     * The document counts come from the caller's grouped count query, because the mapper reads
     * no repository; a folder missing from the map holds no documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folders       the folders
     * @param documentCounts the number of documents filed directly in each folder
     * @return one response per folder
     */
    public List<DocumentFolderResponse> toListResponses(List<DocumentFolder> folders,
                                                        Map<UUID, Long> documentCounts) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentFolderServiceLogConstant.MAPPING_FOLDERS,
                folders.size());

        // Every user who changed one of the folders last
        List<UUID> editorIds = selectEditorIds(folders);

        // Their display names in one lookup; a user who no longer exists has none
        Map<UUID, String> editorNames = findDisplayNames(editorIds);

        // One response per folder, in the given order
        List<DocumentFolderResponse> responses = buildResponses(folders, documentCounts, editorNames);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentFolderServiceLogConstant.FOLDERS_MAPPED,
                responses.size());
        return responses;
    }

    /**
     * Purpose:
     * Maps one folder to its response, as a create or rename answers it.
     *
     * Bigger picture:
     * Builds the response the way the list does, so a changed folder looks the same in both places.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folder        the folder, saved and flushed, so updatedAt is set
     * @param documentCount the number of documents filed directly in it, from the caller's count query
     * @return the response
     */
    public DocumentFolderResponse toResponse(DocumentFolder folder, long documentCount) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentFolderServiceLogConstant.MAPPING_FOLDER,
                folder.getId());

        // The display name of the user who changed the folder last
        Map<UUID, String> editorNames = findDisplayNames(List.of(folder.getUpdatedById()));

        // The response, built as in the list
        List<DocumentFolderResponse> responses = buildResponses(List.of(folder),
                Map.of(folder.getId(), documentCount), editorNames);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentFolderServiceLogConstant.FOLDER_MAPPED,
                folder.getId());
        return responses.getFirst();
    }

    /**
     * Purpose:
     * Collects the last editor of every folder, each user once, in the order first seen.
     *
     * Bigger picture:
     * Lets the editors of a whole list be read in one lookup, however many folders share an editor.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folders the folders
     * @return the distinct editor ids
     */
    private List<UUID> selectEditorIds(List<DocumentFolder> folders) {
        Set<UUID> editorIds = new LinkedHashSet<>();
        for (DocumentFolder folder : folders) {
            editorIds.add(folder.getUpdatedById());
        }
        return new ArrayList<>(editorIds);
    }

    /**
     * Purpose:
     * Finds the display name of each user found: first and last name, or the email when the
     * profile has no name.
     *
     * Bigger picture:
     * Shows the last editor of a folder as the document responses show theirs. A user who no
     * longer exists has no entry, so the response keeps the id without a name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param userIds the users to look up
     * @return the display name per user id
     */
    private Map<UUID, String> findDisplayNames(List<UUID> userIds) {
        Map<UUID, String> names = new HashMap<>();
        if (userIds.isEmpty()) {
            return names;
        }
        for (User user : userQueryService.getUserEntitiesByIds(userIds)) {
            UserProfile profile = user.getProfile();
            String firstName = "";
            String lastName = "";
            if (profile != null && profile.getFirstName() != null) {
                firstName = profile.getFirstName().trim();
            }
            if (profile != null && profile.getLastName() != null) {
                lastName = profile.getLastName().trim();
            }
            String name = (firstName + DocumentConstant.NAME_SEPARATOR + lastName).trim();
            if (name.isEmpty()) {
                name = user.getEmail();
            }
            names.put(user.getId(), name);
        }
        return names;
    }

    /**
     * Purpose:
     * Builds one response per folder, in the given order, with its document count and last editor.
     *
     * Bigger picture:
     * Keeps the order of the repository query, so the library lists folders by name; a folder
     * without a count shows zero documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folders        the folders
     * @param documentCounts the number of documents filed directly in each folder
     * @param editorNames    the display name per editor id
     * @return one response per folder
     */
    private List<DocumentFolderResponse> buildResponses(List<DocumentFolder> folders, Map<UUID, Long> documentCounts,
                                                        Map<UUID, String> editorNames) {
        List<DocumentFolderResponse> responses = new ArrayList<>();
        for (DocumentFolder folder : folders) {
            long documentCount = 0L;
            Long counted = documentCounts.get(folder.getId());
            if (counted != null) {
                documentCount = counted;
            }
            responses.add(DocumentFolderResponse.builder()
                    .id(folder.getId())
                    .parentId(folder.getParentId())
                    .name(folder.getName())
                    .documentCount(documentCount)
                    .updatedBy(new DocumentUserEmbeddedResponse(folder.getUpdatedById(),
                            editorNames.get(folder.getUpdatedById())))
                    .updatedAt(folder.getUpdatedAt())
                    .build());
        }
        return responses;
    }
}
