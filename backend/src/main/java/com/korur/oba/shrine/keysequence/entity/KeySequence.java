package com.korur.oba.shrine.keysequence.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * The key sequence of one kind of item in one organization: the prefix of new keys and the last number handed out.
 *
 * Bigger picture:
 * Keys such as KCTL-23 or KVE-04 are cited in audits, so a number is never handed out twice. An organization has at
 * most one row per kind, which the database enforces with a unique constraint on the organization and the kind. Only
 * the repository's native upserts write a row, and the services read its prefix as a scalar, so this entity is never
 * loaded and left stale by a concurrent claim. It extends BaseEntity, not SoftDeleteBaseEntity, and nothing deletes a
 * row: a deleted row would restart its counter and hand out keys that are already in use.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "key_sequences", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class KeySequence extends BaseEntity {

    // -------------Atts-----------//

    // Organization the sequence belongs to, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Prefix of new keys of this kind; existing keys keep theirs, and the database checks the shape.
    @Column(name = "prefix", length = 10, nullable = false)
    private String prefix;

    // Last number handed out; read-only here, only the repository's atomic upsert raises it.
    @Setter(AccessLevel.NONE)
    @Column(name = "counter", nullable = false, insertable = false, updatable = false)
    private int counter;

    // -------------Enums-----------//

    // Kind of item the sequence numbers, set once with the row.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private KeySequenceKind kind;
}
