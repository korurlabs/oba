package com.korur.oba.shrine.mention.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Records that the text of one entity (the source) refers to another entity (the target), so the
 * target can list where it is mentioned.
 *
 * A mention is derived from the source text and is rebuilt from it, so rows are hard deleted and carry
 * no soft-delete field. A source mentions a target once within an organization, and never itself.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Entity
@Table(name = "entity_mentions", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class EntityMention extends BaseEntity {

    // -------------Atts-----------//

    /**
     * The organization the source and the target belong to; the mention is removed with it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * The kind of entity whose text holds the mention.
     *
     * The column is VARCHAR(32) and deliberately not a native PostgreSQL enum type, so a new mention
     * type needs no migration.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = MentionConstant.TYPE_MAX_LENGTH, nullable = false)
    private MentionEntityType sourceType;

    /**
     * The entity whose text holds the mention.
     */
    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    /**
     * The kind of entity that is mentioned.
     *
     * The column is VARCHAR(32) and deliberately not a native PostgreSQL enum type, so a new mention
     * type needs no migration.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", length = MentionConstant.TYPE_MAX_LENGTH, nullable = false)
    private MentionEntityType targetType;

    /**
     * The entity that is mentioned.
     */
    @Column(name = "target_id", nullable = false)
    private UUID targetId;

    /**
     * The user who wrote the mention; null once that user has been deleted, because the mention
     * outlives its author.
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdById;

    /**
     * True when the user was reached by a broadcast without being named.
     */
    @Column(name = "via_broadcast", nullable = false)
    private boolean viaBroadcast;

    /**
     * The target's label at the last save of the source; null when no label was stored.
     *
     * Only the source's own app may show it. It may show it to every reader of the source only where the
     * author alone can edit the source, as with a chat message. Any other source resolves labels for the
     * current reader with
     * {@link com.korur.oba.shrine.mention.provider.MentionProvider#resolveReadable}, and the mention
     * endpoints never return this value.
     */
    @Column(name = "target_label", length = MentionConstant.TARGET_LABEL_MAX_LENGTH, nullable = true)
    private String targetLabel;

    /**
     * The zero-based order of the mention within its target type; never negative.
     */
    @Column(name = "position", nullable = false)
    private int position;
}
