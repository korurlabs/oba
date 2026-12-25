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
 * A chat space: a set of channels of one organization that only its readers see.
 *
 * Bigger picture:
 * Readers are the people in {@link ChatSpaceMember} and the members of the groups in
 * {@link ChatSpaceOrganizationGroup}. A channel joins a space through the spaceId column of {@link ChatChannel},
 * whose foreign key blocks removing a space row that a channel points at. Organization and creator are plain IDs.
 * The version is Hibernate's optimistic lock: every update names the version it read and is refused with 409 when
 * the stored one differs, so two admins who rename the same space cannot overwrite each other unseen.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "name", length = 80, nullable = false)
    private String name;

    /**
     * Place of the space in the organization's shared order, lowest first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "position", nullable = false)
    private int position;

    /**
     * Organization the space belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /**
     * User who created the space; null when made with the organization or by a migration, or once the creator is
     * gone.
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
