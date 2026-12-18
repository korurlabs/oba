package com.korur.oba.shrine.document.dto.response.document;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentSnapshotEmbeddedResponse;
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentUserEmbeddedResponse;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.enums.common.DocumentType;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;

/**
 * Purpose:
 * Every field of one document, answered by the detail and by every write of
 * {@link com.korur.oba.shrine.document.controller.document.DocumentController}.
 *
 * Bigger picture:
 * The file URLs are short-lived signed URLs of the private blob container, so a client opens
 * them soon rather than storing them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-22
 * @updated 2026-12-16
 * @param id                   the document id
 * @param title                the title
 * @param type                 the kind of document
 * @param language             the language of the content
 * @param entityType           the kind of owner
 * @param entityId             the owner
 * @param relationId           the owning relation, or null for another kind of owner
 * @param relationName         the name of that relation
 * @param legalEntityId        the issuing legal entity
 * @param legalEntityShortName its short name
 * @param templateId           the template it was made from, or null
 * @param folderId             the folder it is filed in, or null at the root of the library
 * @param ready                true once both files are stored
 * @param snapshotCount        the number of PDF snapshots on mails
 * @param updatedBy            the user who changed it last
 * @param updatedAt            the last change, UTC
 * @param createdAt            the creation time, UTC
 * @param htmlUrl              the signed read URL of the HTML file; null before the first upload
 * @param pdfUrl               the signed read URL of the PDF file; null before the first upload
 * @param kind                 HTML or FILE
 * @param fileName             the original name of the stored file of a FILE document
 * @param contentType          the content type of that file
 * @param fileSize             its size in bytes
 * @param sourceModifiedAt     its last change in the library it was imported from
 * @param sourceModifiedBy     who made that change, as the library names them
 * @param fileUrl              the signed URL that downloads the stored file under its original name
 * @param snapshots            the PDF snapshots on mails, newest first
 */
@Schema(description = "Document detail")
public record DocumentDetailResponse(

        @Schema(description = "Document id", example = "5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a")
        UUID id,

        @Schema(description = "Title of the document", example = "Proposal security check")
        String title,

        @Schema(description = "Kind of document; null on a FILE document", nullable = true, example = "PROPOSAL")
        DocumentType type,

        @Schema(description = "Language of the content; null on a FILE document", nullable = true, example = "NL")
        DocumentLanguage language,

        @Schema(description = "Kind of owner; null on a FILE document", nullable = true, example = "RELATION")
        DocumentEntityType entityType,

        @Schema(description = "Owner of the document; null on a FILE document", nullable = true,
                example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        UUID entityId,

        @Schema(description = "Relation that owns the document; null for another kind of owner", nullable = true,
                example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        UUID relationId,

        @Schema(description = "Name of that relation", nullable = true, example = "Fabrikam B.V.")
        String relationName,

        @Schema(description = "Legal entity that issues the document; null on a FILE document", nullable = true,
                example = "2c4e6a8b-1d3f-4a5b-8c7d-9e0f1a2b3c4d")
        UUID legalEntityId,

        @Schema(description = "Short name of that legal entity", nullable = true, example = "Korur B.V.")
        String legalEntityShortName,

        @Schema(description = "Template the document was made from; null for a local file or a deleted template",
                nullable = true, example = "8b3e1f2a-4c5d-4e6f-9a0b-1c2d3e4f5a6b")
        UUID templateId,

        @Schema(description = "Folder the document is filed in; null at the root of the library", nullable = true,
                example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID folderId,

        @Schema(description = "True once both the HTML and the PDF file are stored", example = "true")
        boolean ready,

        @Schema(description = "Number of PDF snapshots attached to mails", example = "2")
        long snapshotCount,

        @Schema(description = "User who changed the document last")
        DocumentUserEmbeddedResponse updatedBy,

        @Schema(description = "Last change", example = "2026-11-14T09:30:00Z")
        Instant updatedAt,

        @Schema(description = "Creation timestamp", example = "2026-11-14T09:00:00Z")
        Instant createdAt,

        @Schema(description = "Signed, short-lived read URL of the HTML file; null before upload", nullable = true)
        String htmlUrl,

        @Schema(description = "Signed, short-lived read URL of the PDF file; null before upload", nullable = true)
        String pdfUrl,

        @Schema(description = "HTML for a designed document, FILE for one stored file", example = "FILE")
        DocumentKind kind,

        @Schema(description = "Original name of the stored file; null on an HTML document", nullable = true,
                example = "Offerte Fabrikam.docx")
        String fileName,

        @Schema(description = "Content type of the stored file; null on an HTML document", nullable = true,
                example = "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        String contentType,

        @Schema(description = "Size of the stored file in bytes; null on an HTML document", nullable = true,
                example = "48213")
        Long fileSize,

        @Schema(description = "Last change of the file in the library it was imported from; null when not imported",
                nullable = true, example = "2025-03-02T14:10:00Z")
        Instant sourceModifiedAt,

        @Schema(description = "Who last changed the file in the library it was imported from; null when not imported",
                nullable = true, example = "Jan de Vries")
        String sourceModifiedBy,

        @Schema(description = "Signed, short-lived URL that downloads the stored file under its original name; "
                + "null on an HTML document", nullable = true)
        String fileUrl,

        @Schema(description = "PDF snapshots on mails, newest first")
        List<DocumentSnapshotEmbeddedResponse> snapshots
) {
}
