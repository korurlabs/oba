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
 * Entity representing a collapsible group of channels inside one
 * {@link ChatSpace}.
 *
 * A group belongs to the organization of its space, and its channels belong
 * to the same space; the services keep both true. Deleting a group is soft,
 * so the service moves its channels out of it first.
 */
@Entity
@Table(name = "chat_space_groups", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class ChatSpaceGroup extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    /**
     * Display name, trimmed; two groups may share a name.
     */
    @Column(name = "name", length = 80, nullable = false)
    private String name;

    /**
     * Place of the group in its space, lowest first.
     */
    @Column(name = "position", nullable = false)
    private int position;

    /**
     * Space the group belongs to.
     */
    @Column(name = "space_id", nullable = false)
    private UUID spaceId;

    /**
     * Organization of the space, so a lookup by ID is scoped without loading
     * the space.
     */
    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /**
     * User who created the group; null once the creator is deleted.
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdBy;
}
