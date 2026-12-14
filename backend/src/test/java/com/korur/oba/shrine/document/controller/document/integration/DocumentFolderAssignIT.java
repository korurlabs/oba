package com.korur.oba.shrine.document.controller.document.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves that a document is created in a folder, sits at the root without one, and that a folder
 * of another organization answers 404.
 *
 * Bigger picture:
 * Runs through the real security chain and database, so the composite foreign key is real too.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
class DocumentFolderAssignIT extends AbstractOtakDocumentsIT {

    private static final String DOCUMENTS_PATH = "/documents";
    private static final String FOLDERS_PATH = "/document-folders";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person admin;
    private Person member;
    private Person guest;
    private Person otherAdmin;
    private String legalEntityId;
    private String relationId;

    /**
     * Purpose:
     * Creates two organizations with their admins, a member and a guest, and a legal entity and relation to
     * own the documents.
     *
     * Bigger picture:
     * Gives every test a valid owner and the foreign organization it needs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "docfolderadmin");
        member = signInAs(tenant, OrganizationMemberRole.MEMBER, "docfoldermember");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "docfolderguest");
        otherAdmin = signInAs(otherTenant, OrganizationMemberRole.ADMIN, "docfolderother");
        legalEntityId = createLegalEntity(tenant, admin, "Korur " + uniqueSuffix().substring(0, 6));
        relationId = createRelation(tenant, admin, "Relation " + uniqueSuffix());
    }

    // ---- helpers ----

    /**
     * Purpose:
     * Builds the JSON body of a document create, with a folderId when one is given.
     *
     * Bigger picture:
     * Leaves the folderId out for the root, as clients do.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId the folder, or null for the root
     * @return the JSON body
     */
    private String documentBody(String folderId) {
        String folderPart = "";
        if (folderId != null) {
            folderPart = ",\"folderId\":\"" + folderId + "\"";
        }
        return "{\"entityType\":\"RELATION\",\"entityId\":\"" + relationId + "\",\"legalEntityId\":\""
                + legalEntityId + "\",\"title\":\"Proposal Fabrikam\",\"type\":\"PROPOSAL\",\"language\":\"EN\""
                + folderPart + "}";
    }

    /**
     * Purpose:
     * Creates a folder through the API and returns its id as text.
     *
     * Bigger picture:
     * The tests then file documents in folders made the way clients make them.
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
    private String createFolder(Tenant owner, Person caller, String name, String parentId) throws Exception {
        String body = "{\"name\":\"" + name + "\"}";
        if (parentId != null) {
            body = "{\"name\":\"" + name + "\",\"parentId\":\"" + parentId + "\"}";
        }
        MvcResult result = mockMvc.perform(in(owner, post(FOLDERS_PATH), caller.jwt(), body))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    /**
     * Purpose:
     * Reads the folder id stored on a document row.
     *
     * Bigger picture:
     * Proves the filing in the database, not only in the answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param documentId the document
     * @return the folder id as text, or null at the root
     */
    private String storedFolderId(String documentId) {
        return jdbcTemplate.queryForObject("SELECT folder_id::text FROM shrine.documents WHERE id = ?::uuid",
                String.class, documentId);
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
    private String uniqueName(String prefix) {
        return prefix + " " + uniqueSuffix();
    }

    // ---- create ----

    /**
     * Purpose:
     * Proves that a document created with a folderId is filed there and the answer names the folder.
     *
     * Bigger picture:
     * Creating a document inside the open folder is how users fill the library.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A document created with a folderId is filed there and the answer names the folder")
    void create_withFolderId_filesTheDocument() throws Exception {
        // Arrange
        String folderId = createFolder(tenant, admin, uniqueName("Contracts"), null);

        // Act
        MvcResult result = mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(folderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.folderId").value(folderId))
                .andReturn();

        // Assert
        assertThat(storedFolderId(read(result, "$.data.id"))).isEqualTo(folderId);
    }

    /**
     * Purpose:
     * Proves that a document created without a folderId sits at the root.
     *
     * Bigger picture:
     * Clients that know nothing of folders keep working as before.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("A document created without a folderId sits at the root")
    void create_withoutFolderId_isAtTheRoot() throws Exception {
        // Act
        MvcResult result = mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.folderId").doesNotExist())
                .andReturn();

        // Assert
        assertThat(storedFolderId(read(result, "$.data.id"))).isNull();
    }

    /**
     * Purpose:
     * Proves that a folder of another organization answers 404 DOC_NOT_003 and stores no document.
     *
     * Bigger picture:
     * A document must never be filed in the library of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    @DisplayName("Creating in a folder of another organization answers 404 DOC_NOT_003 and stores no document")
    void create_withFolderOfAnotherOrganization_answers404AndStoresNothing() throws Exception {
        // Arrange
        String foreignFolderId = createFolder(otherTenant, otherAdmin, uniqueName("Foreign"), null);

        // Act and assert
        mockMvc.perform(in(tenant, post(DOCUMENTS_PATH), admin.jwt(), documentBody(foreignFolderId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DOC_NOT_003"));
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.documents WHERE organization_id = ?",
                Integer.class, tenant.organization().getId());
        assertThat(count).isZero();
    }
}
