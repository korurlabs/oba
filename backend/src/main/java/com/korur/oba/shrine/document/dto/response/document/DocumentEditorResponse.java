package com.korur.oba.shrine.document.dto.response.document;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * What the browser needs to open a document in the Euro Office editor: where the editor is
 * served, and the editor config signed as a whole with its token inside. The config is the
 * editor's own protocol, so it stays a map and is passed to the editor unchanged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @param documentServerUrl the public address of the editor, without a trailing slash
 * @param config            the editor config, its signature in the key token
 */
@Builder
@Schema(description = "Signed config to open a document in the Euro Office editor")
public record DocumentEditorResponse(
        @Schema(description = "Public address of the editor; the browser loads "
                + "{documentServerUrl}/web-apps/apps/api/documents/api.js",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "https://otak.korur.com/office")
        String documentServerUrl,

        @Schema(description = "Editor config for DocsAPI.DocEditor: document (fileType, key, title, url, "
                + "permissions), documentType (word or cell), editorConfig (mode, lang, callbackUrl, user, "
                + "customization) and token, a JWT valid for 5 minutes",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Map<String, Object> config) {
}
