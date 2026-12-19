package com.korur.oba.shrine.document.controller.document;

// 1. Framework-level
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.controller.document.DocumentEditorControllerLogConstant;
import com.korur.oba.shrine.document.dto.internal.DocumentEditorFileInternal;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;

/**
 * Purpose:
 * The addresses the Euro Office editor server calls inside the cluster: the download of the file it opens.
 *
 * Bigger picture:
 * These paths run on the editor's own security chain
 * ({@link com.korur.oba.dojo.security.config.EuroOfficeSecurityConfig}): a request is let through only with
 * a token signed with the secret Oba shares with the editor, whose payload names this very path. No user
 * session or API token opens them, so the handlers carry no role check, and the organization and document
 * come only from the signed path. The public API routes hide these paths; only the editor pod reaches them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/documents/integrations/euro-office")
@Tag(name = "Documents | Euro Office Integration",
        description = "Downloads the Euro Office editor server makes, signed with the shared editor secret")
public class DocumentEditorController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentEditorController.class);

    private final DocumentQueryService documentQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Answers the stored file of a document to the editor server that opens it.
     *
     * Bigger picture:
     * Answers the raw bytes, not the JSON envelope, because the editor server reads the file as it is.
     * The file is streamed from storage to the editor, and Spring closes the stream once it is written.
     * The editor config names this address as the document's url, and the editor signs its download with
     * that url, so a token for one document never downloads another.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization named by the signed path
     * @param documentId     the document named by the signed path
     * @return 200 with the file's stream, stored length and media type
     */
    @GetMapping("/{organizationId}/{documentId}/file")
    @Operation(summary = "Download a document file for the editor",
            description = "Called by the Euro Office editor server inside the cluster, never by a browser. "
                    + "Authorized by the editor's HS256 token in the Authorization header, whose payload url must "
                    + "name this path; no user JWT or API token. Answers the stored .docx or .xlsx file")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The file, with its media type"),
            @ApiResponse(responseCode = "401", description = "Missing, wrongly signed or expired editor token, a "
                    + "token for another path, or the editor not configured"),
            @ApiResponse(responseCode = "404", description = "Document not found or of another organization "
                    + "(DOC_NOT_002)"),
            @ApiResponse(responseCode = "422", description = "Not a .docx or .xlsx file, no stored file, or a file "
                    + "over the editor's size limit (DOC_VAL_008)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<InputStreamResource> downloadFileForEditor(
            @PathVariable UUID organizationId,
            @PathVariable UUID documentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DocumentEditorControllerLogConstant.EDITOR_FILE_REQUEST,
                documentId, organizationId);

        DocumentEditorFileInternal file = documentQueryService.readFileForEditor(organizationId, documentId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DocumentEditorControllerLogConstant.EDITOR_FILE_COMPLETED, documentId, file.contentLength());
        // A private file: no cache between the editor and Oba keeps a copy.
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.contentLength())
                .cacheControl(CacheControl.noStore())
                .body(new InputStreamResource(file.content()));
    }
}
