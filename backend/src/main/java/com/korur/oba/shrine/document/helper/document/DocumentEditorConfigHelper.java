package com.korur.oba.shrine.document.helper.document;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.shrine.document.constant.document.DocumentEditorConstant.*;
import static com.korur.oba.shrine.document.constant.service.document.DocumentServiceLogConstant.*;

import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.dto.response.document.DocumentEditorResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEditorMode;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Builds and signs the config that opens one document in the Euro Office editor.
 *
 * Bigger picture:
 * The editor server trusts only what Oba signed with the shared secret, so the whole config is
 * signed and the token travels inside it. The file and callback addresses point at Oba's
 * integration paths inside the cluster and carry the organization, so the editor server never
 * reaches another tenant's document. The document key is the stored blob's name: it changes
 * exactly when the file changes and survives renames and moves, so co-editors join one session.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @see com.korur.oba.shrine.document.service.document.impl.DocumentQueryServiceImpl
 */
@Component
@RequiredArgsConstructor
public class DocumentEditorConfigHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentEditorConfigHelper.class);

    private final EuroOfficeProperties euroOfficeProperties;
    private final EuroOfficeJwtHelper euroOfficeJwtHelper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Tells the file type of a document as the editor names it: the lower-case extension of its file name.
     *
     * Bigger picture:
     * The extension decides whether the file opens in the editor and as which document type.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param document the document
     * @return the extension without its dot, or an empty string without a file name or extension
     */
    public String findFileType(Document document) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, FINDING_FILE_TYPE, document.getId());

        // The editor names a file type by the lower-case extension of the file name
        String fileType = findExtension(document.getFileName());

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, FILE_TYPE_FOUND, document.getId(), fileType);
        return fileType;
    }

    /**
     * Purpose:
     * Reads the lower-case extension of a file name, without its dot.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param fileName the file name, possibly missing
     * @return the extension, or an empty string without a file name or extension
     */
    private String findExtension(String fileName) {
        // A document without a file or without an extension has no type the editor knows
        if (fileName == null || !fileName.contains(EXTENSION_SEPARATOR)) {
            return "";
        }
        return fileName.substring(fileName.lastIndexOf(EXTENSION_SEPARATOR) + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Purpose:
     * Builds the signed editor config of a document for the caller, in the given mode.
     *
     * Bigger picture:
     * Called after the access, configuration and format checks, so every value here is known to be usable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization the document belongs to
     * @param document       the editable document
     * @param fileType       its file type, a key of {@code DOCUMENT_TYPE_BY_FILE_TYPE}
     * @param user           the caller, shown to co-editors and recorded as editor on save
     * @param mode           edit or view
     * @return the editor's public address and the signed config
     */
    public DocumentEditorResponse buildEditorResponse(UUID organizationId, Document document, String fileType,
                                                      User user, DocumentEditorMode mode) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, BUILDING_EDITOR_CONFIG, document.getId(), mode);

        // The key names the stored file version, so co-editors share one session until the file changes
        String documentKey = selectKeyOfBlob(document.getFileBlobUrl());
        // The editor server fetches the file and posts the save to Oba's integration paths for this document
        String integrationUrl = withoutTrailingSlash(euroOfficeProperties.getBackendUrl()) + INTEGRATION_PATH
                + organizationId + PATH_SEPARATOR + document.getId();
        // The document part: what is opened, from where, and what the caller may do with it
        Map<String, Object> documentPart = buildDocumentPart(document, fileType, documentKey,
                integrationUrl + FILE_PATH_SUFFIX, mode);
        // The caller appears to co-editors by name, in the editor's language closest to their own
        Map<String, Object> editorPart = buildEditorPart(user, findDisplayName(user), findEditorLanguage(user),
                integrationUrl + CALLBACK_PATH_SUFFIX, mode);
        // The whole config, as the editor reads it
        String documentType = DOCUMENT_TYPE_BY_FILE_TYPE.get(fileType);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put(KEY_DOCUMENT, documentPart);
        config.put(KEY_DOCUMENT_TYPE, documentType);
        config.put(KEY_EDITOR_CONFIG, editorPart);
        // The editor server refuses any config that does not carry Oba's signature over all of it
        String token = euroOfficeJwtHelper.sign(config);
        config.put(KEY_TOKEN, token);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, EDITOR_CONFIG_BUILT, document.getId(), documentType);
        return DocumentEditorResponse.builder()
                .documentServerUrl(withoutTrailingSlash(euroOfficeProperties.getPublicUrl()))
                .config(config)
                .build();
    }

    /**
     * Purpose:
     * Tells the document key of the document's stored file, the key an editing session of it is opened with.
     *
     * Bigger picture:
     * A save callback names the key of its session; only a key equal to this one may replace the stored file.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param document the document
     * @return the key, or an empty string when the document has no stored file
     */
    public String findDocumentKey(Document document) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, FINDING_DOCUMENT_KEY, document.getId());

        // The key is the stored blob's name, so it changes exactly when the file changes
        String documentKey = selectKeyOfBlob(document.getFileBlobUrl());

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, DOCUMENT_KEY_FOUND, document.getId(), documentKey);
        return documentKey;
    }

    /**
     * Purpose:
     * Reads the document key from the stored file's address: the blob name without its extension.
     *
     * Bigger picture:
     * Every stored file gets a new random blob name, so a saved version never reuses a key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param fileBlobUrl the address of the stored file, null without one
     * @return the blob name without extension, a UUID; an empty string without a stored file
     */
    private String selectKeyOfBlob(String fileBlobUrl) {
        // A document without a stored file has no editing session
        if (fileBlobUrl == null) {
            return "";
        }
        String blobName = fileBlobUrl.substring(fileBlobUrl.lastIndexOf(PATH_SEPARATOR) + 1);
        // A blob stored without an extension is its own key
        if (!blobName.contains(EXTENSION_SEPARATOR)) {
            return blobName;
        }
        return blobName.substring(0, blobName.indexOf(EXTENSION_SEPARATOR));
    }

    /**
     * Purpose:
     * Removes trailing slashes from a configured address, so paths are appended with exactly one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param address the configured address
     * @return the trimmed address without trailing slashes
     */
    private String withoutTrailingSlash(String address) {
        String trimmed = address.trim();
        // An address configured with several trailing slashes loses all of them
        while (trimmed.endsWith(PATH_SEPARATOR)) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /**
     * Purpose:
     * Builds the document part of the config.
     *
     * Bigger picture:
     * Download and print stay open in both modes, as on the detail page; editing follows the mode.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private Map<String, Object> buildDocumentPart(Document document, String fileType, String documentKey,
                                                  String fileUrl, DocumentEditorMode mode) {
        Map<String, Object> permissions = new LinkedHashMap<>();
        permissions.put(KEY_EDIT, mode.isEditing());
        permissions.put(KEY_DOWNLOAD, true);
        permissions.put(KEY_PRINT, true);

        Map<String, Object> documentPart = new LinkedHashMap<>();
        documentPart.put(KEY_FILE_TYPE, fileType);
        documentPart.put(KEY_KEY, documentKey);
        documentPart.put(KEY_TITLE, document.getFileName());
        documentPart.put(KEY_URL, fileUrl);
        documentPart.put(KEY_PERMISSIONS, permissions);
        return documentPart;
    }

    /**
     * Purpose:
     * Builds the editorConfig part: mode, language, callback, the caller and the save behaviour.
     *
     * Bigger picture:
     * The file is saved when the last editor closes it (no force save), so one session writes one new version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private Map<String, Object> buildEditorPart(User user, String displayName, String language, String callbackUrl,
                                                DocumentEditorMode mode) {
        Map<String, Object> editorUser = new LinkedHashMap<>();
        editorUser.put(KEY_ID, user.getId().toString());
        editorUser.put(KEY_NAME, displayName);

        Map<String, Object> customization = new LinkedHashMap<>();
        customization.put(KEY_FORCESAVE, false);
        customization.put(KEY_AUTOSAVE, true);

        Map<String, Object> editorPart = new LinkedHashMap<>();
        editorPart.put(KEY_MODE, mode.getEditorValue());
        editorPart.put(KEY_LANG, language);
        editorPart.put(KEY_CALLBACK_URL, callbackUrl);
        editorPart.put(KEY_USER, editorUser);
        editorPart.put(KEY_CUSTOMIZATION, customization);
        return editorPart;
    }

    /**
     * Purpose:
     * Gives the caller's name as co-editors see it: first and last name, or the email without a name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private String findDisplayName(User user) {
        UserProfile profile = user.getProfile();
        // A user without a profile is known to co-editors by email
        if (profile == null) {
            return user.getEmail();
        }
        String name = "";
        // The first name opens the display name when the user gave one
        if (profile.getFirstName() != null) {
            name = profile.getFirstName().trim();
        }
        // The last name follows the first, or stands alone without one
        if (profile.getLastName() != null) {
            name = (name + DocumentConstant.NAME_SEPARATOR + profile.getLastName().trim()).trim();
        }
        // A profile without any name falls back to the email
        if (name.isEmpty()) {
            return user.getEmail();
        }
        return name;
    }

    /**
     * Purpose:
     * Picks the editor language for the caller: Dutch or Turkish when preferred, English otherwise.
     *
     * Bigger picture:
     * Otak is translated into these three languages, so the editor matches the rest of the app.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private String findEditorLanguage(User user) {
        UserProfile profile = user.getProfile();
        // A user who chose no language gets the editor in English
        if (profile == null || profile.getUserPreferredLanguage() == null) {
            return LANGUAGE_ENGLISH;
        }
        // Dutch and Turkish match Otak's translations; any other language falls back to English
        switch (profile.getUserPreferredLanguage()) {
            case DUTCH:
                return LANGUAGE_DUTCH;
            case TURKISH:
                return LANGUAGE_TURKISH;
            default:
                return LANGUAGE_ENGLISH;
        }
    }
}
