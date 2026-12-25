package com.korur.oba.apps.chat.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.enums.ChatDirectKind;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * Entity representing one chat channel of an organization.
 *
 * Bigger picture:
 * Messages, threads and read states belong to exactly one channel. A
 * {@link ChatChannelVisibility#PUBLIC} channel is read by every active member
 * of the organization and has no member rows; a
 * {@link ChatChannelVisibility#DIRECT} channel is read only by the users in
 * {@link ChatChannelMember}. Deleting a channel is soft, so its content is
 * kept and only hidden. A purpose other than
 * {@link ChatChannelPurpose#GENERAL} is held by at most one live
 * channel of the organization, and only by a public text channel, because
 * every member has to read what is posted to it automatically; the database
 * enforces both. The organization and the creator are plain ID columns, so a
 * channel is read without loading either. The version is Hibernate's
 * optimistic lock: a write from a copy older than the stored row fails instead
 * of overwriting a newer change.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Entity
@Table(name = "chat_channels", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class ChatChannel extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    /**
     * Display name, trimmed; two channels may share a name.
     */
    @Column(name = "name", length = 80, nullable = false)
    private String name;

    /**
     * URL segment of the channel in the web app, built from the name and unique among
     * the live channels of the organization. Only the server sets it, on create and on
     * a rename that changes the name's slug.
     */
    @Column(name = "slug", length = 80, nullable = false)
    private String slug;

    /**
     * Organization the channel belongs to.
     */
    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /**
     * User who created the channel; null for channels created with the
     * organization or by a migration, and once the creator is deleted.
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdBy;

    /**
     * {@link ChatSpace} whose readers read the channel; null for a direct conversation and for a channel with a
     * purpose, which every member reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "space_id", nullable = true)
    private UUID spaceId;

    /**
     * {@link ChatSpaceGroup} of the channel's space the channel is listed under; null at the top of its space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "space_group_id", nullable = true)
    private UUID spaceGroupId;

    /**
     * Place of the channel among its group, or among the ungrouped channels of its space, lowest first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "position", nullable = false)
    private int position;

    /**
     * Short description shown next to the channel name; null when none is set.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "topic", length = 250, nullable = true)
    private String topic;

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

    // -------------Enums-----------//

    /**
     * How the channel behaves; set at creation and never changed.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false, updatable = false)
    private ChatChannelType type = ChatChannelType.TEXT;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "purpose", nullable = false)
    private ChatChannelPurpose purpose = ChatChannelPurpose.GENERAL;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "visibility", nullable = false)
    private ChatChannelVisibility visibility;

    /**
     * ONE_TO_ONE or GROUP for a {@link ChatChannelVisibility#DIRECT} channel; null for any other.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "direct_kind", nullable = true, updatable = false)
    private ChatDirectKind directKind;

    /**
     * The two user IDs of a ONE_TO_ONE conversation, sorted and joined by a
     * colon, unique among the organization's live channels; null otherwise.
     */
    @Column(name = "direct_key", length = 80, nullable = true, updatable = false)
    private String directKey;
}
