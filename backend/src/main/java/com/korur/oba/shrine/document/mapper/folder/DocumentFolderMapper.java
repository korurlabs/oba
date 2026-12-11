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
 * Builds the responses of document folders. The last editor of every folder is read through
 * {@link UserQueryService} in one batch per list, never once per folder.
 *
 * Called only inside a transaction of
 * {@link com.korur.oba.shrine.document.service.folder.impl.DocumentFolderQueryServiceImpl}.
 */
@Component
@RequiredArgsConstructor
public class DocumentFolderMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentFolderMapper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Maps the folders of an organization to their responses, in the given order.
     *
     * The document counts come from the caller's grouped count query, because the mapper reads
     * no repository; a folder missing from the map holds no documents.
     *
     * @param folders        the folders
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
     * Maps one folder to its response, as a create or rename answers it.
     *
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

    private List<UUID> selectEditorIds(List<DocumentFolder> folders) {
        Set<UUID> editorIds = new LinkedHashSet<>();
        for (DocumentFolder folder : folders) {
            editorIds.add(folder.getUpdatedById());
        }
        return new ArrayList<>(editorIds);
    }

    /**
     * The display name of each user found: first and last name, or the email when the profile
     * has no name, as the document responses show the last editor.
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
