package com.korur.oba.apps.chat.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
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
 * Purpose:
 * A collapsible group of channels inside one {@link ChatSpace}.
 *
 * Bigger picture:
 * A channel is listed under a group through the spaceGroupId column of {@link ChatChannel}. The database does not
 * check that a group shares its space's organization or that its channels are in its space; the writing code must.
 * Deleting is soft, and the foreign key clears a channel's group only on a hard delete, so channels leave first.
 * The version is Hibernate's optimistic lock: a write from a copy older than the stored row fails instead of
 * overwriting a newer change.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "name", length = 80, nullable = false)
    private String name;

    /**
     * Place of the group in its space, lowest first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "position", nullable = false)
    private int position;

    /**
     * Space the group belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "space_id", nullable = false)
    private UUID spaceId;

    /**
     * Organization of the space, so a lookup by ID is scoped without loading the space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /**
     * User who created the group; null once the creator is deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdBy;

    /**
     * Optimistic locking counter, raised by every write, so a client that updates an older version is refused
     * instead of overwriting a newer change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Version
    @Column(name = "version", nullable = false)
    private long version;
}
