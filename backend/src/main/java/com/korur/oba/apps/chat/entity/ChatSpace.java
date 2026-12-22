package com.korur.oba.apps.chat.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Entity representing a chat space: a set of channels of one organization
 * that only its readers see.
 *
 * The readers are the people named in {@link ChatSpaceMember} and the members
 * of the organization groups linked in {@link ChatSpaceOrganizationGroup}.
 * Deleting a space is soft, so the channels it held keep pointing at a row.
 * The organization and the creator are plain ID columns, as on
 * {@link ChatChannel}.
 */
@Entity
@Table(name = "chat_spaces", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class ChatSpace extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    /**
     * Display name, trimmed; two spaces may share a name.
     */
    @Column(name = "name", length = 80, nullable = false)
    private String name;

    /**
     * Place of the space in the organization's shared order, lowest first.
     */
    @Column(name = "position", nullable = false)
    private int position;

    /**
     * Organization the space belongs to.
     */
    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /**
     * User who created the space; null for a space created with the
     * organization or by a migration, and once the creator is deleted.
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdBy;
}
