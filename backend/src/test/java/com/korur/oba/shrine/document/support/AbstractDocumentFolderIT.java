package com.korur.oba.shrine.document.support;

// 1. Framework-level
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;

/**
 * Purpose:
 * Shares the document folder fixtures of the folder ITs: a folder row inserted with plain SQL and a document filed in a folder.
 *
 * Bigger picture:
 * The list, create, rename, move and delete ITs then set up their folders the same way and need no other endpoint to do it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public abstract class AbstractDocumentFolderIT extends AbstractOtakDocumentsIT {

    protected static final String FOLDERS_PATH = "/document-folders";
    protected static final String DOCUMENTS_PATH = "/documents";

    /**
     * Purpose:
     * Inserts a folder row with plain SQL and returns its id.
     *
     * Bigger picture:
     * The folder tests then need no create endpoint and can set the editor directly.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param owner    the organization that owns the folder
     * @param parentId the folder above it, or null for the root
     * @param name     the folder name, stored as given
     * @param editor   the user recorded as creator and last editor
     * @return the id of the inserted folder
     */
    protected UUID insertFolder(Tenant owner, UUID parentId, String name, Person editor) {
        return jdbcTemplate.queryForObject("INSERT INTO shrine.document_folders (organization_id, parent_id, name, "
                + "created_by_id, updated_by_id) VALUES (?, ?, ?, ?, ?) RETURNING id", UUID.class,
                owner.organization().getId(), parentId, name, editor.user().getId(), editor.user().getId());
    }

    /**
     * Purpose:
     * Creates a document through the documents endpoint and files it in the given folder.
     *
     * Bigger picture:
     * The folder tests then prove their rules on the same document rows the library shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param tenant   the organization that owns the document
     * @param admin    the admin who creates the document and its legal entity and relation
     * @param folderId the folder to file the document in
     * @return the id of the created document
     */
    protected String createDocumentInFolder(Tenant tenant, Person admin, UUID folderId) throws Exception {
        String legalEntityId = createLegalEntity(tenant, admin, "Korur " + uniqueSuffix().substring(0, 6));
        String relationId = createRelation(tenant, admin, "Relation " + uniqueSuffix());
        String body = "{\"entityType\":\"RELATION\",\"entityId\":\"" + relationId + "\",\"legalEntityId\":\""
                + legalEntityId + "\",\"title\":\"Proposal\",\"type\":\"PROPOSAL\",\"language\":\"EN\"}";
        String documentId = read(mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), body))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        jdbcTemplate.update("UPDATE shrine.documents SET folder_id = ? WHERE id = ?::uuid", folderId, documentId);
        return documentId;
    }
}
