package com.korur.oba.shrine.document.entity.folder;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing a document folder, a row of shrine.document_folders: a named place in
 * the organization's document library that holds documents and other folders, as a folder of
 * a SharePoint library does.
 *
 * Tree. parentId names the folder above this one; null puts the folder at the root of the
 * library. It is a plain column, not a relation, because the tree is always read flat for the
 * whole organization and assembled by the client. Folders nest without a depth limit.
 *
 * Organization scoping. Every lookup goes through
 * {@link com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository#findByIdAndOrganizationId}
 * or reads by organization. The composite foreign key on (parent_id, organization_id) keeps a
 * folder under a parent of its own organization, and a unique index keeps sibling names
 * unique, case ignored.
 */
@Entity
@Table(name = "document_folders", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DocumentFolder extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the folder, set once on create from the checked request header.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Folder above this one; null for a folder at the root of the library.
     */
    @Column(name = "parent_id")
    private UUID parentId;

    /**
     * Name shown in the library, stored trimmed; unique among its siblings, case ignored.
     */
    @Column(name = "name", length = 100, nullable = false)
    private String name;

    /**
     * User who created the folder, set once on create.
     */
    @Column(name = "created_by_id", nullable = false, updatable = false)
    private UUID createdById;

    /**
     * User who renamed or moved the folder last; with updatedAt it tells who changed it when.
     */
    @Column(name = "updated_by_id", nullable = false)
    private UUID updatedById;
}
