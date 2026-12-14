package com.korur.oba.shrine.document.support;

// 1. Framework-level
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;

/**
 * Purpose:
 * Shares the document folder fixtures of the folder ITs: a folder row inserted with plain SQL, a folder created through the API and a document filed in a folder.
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

    /**
     * Purpose:
     * Builds the JSON body of a folder create.
     *
     * Bigger picture:
     * Leaves out parentId for a root folder, as clients do.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param name     the name
     * @param parentId the parent, or null for the root
     * @return the JSON body
     */
    protected String createBody(String name, UUID parentId) {
        if (parentId == null) {
            return "{\"name\":\"" + name + "\"}";
        }
        return "{\"name\":\"" + name + "\",\"parentId\":\"" + parentId + "\"}";
    }

    /**
     * Purpose:
     * Creates a folder through the API and returns its id.
     *
     * Bigger picture:
     * Builds folder trees through the real create path, where the create rules themselves are under test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param owner    the organization
     * @param caller   the caller
     * @param name     the name
     * @param parentId the parent, or null for the root
     * @return the id of the new folder
     * @throws Exception when the request fails
     */
    protected UUID createFolder(Tenant owner, Person caller, String name, UUID parentId) throws Exception {
        MvcResult result = mockMvc.perform(in(owner, post(FOLDERS_PATH), caller.jwt(), createBody(name, parentId)))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(result, "$.data.id"));
    }

    /**
     * Purpose:
     * Makes a folder name no other test uses.
     *
     * Bigger picture:
     * The ITs share one database, so root names must not collide.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param prefix the readable start of the name
     * @return the unique name
     */
    protected String uniqueName(String prefix) {
        return prefix + " " + uniqueSuffix();
    }
}
