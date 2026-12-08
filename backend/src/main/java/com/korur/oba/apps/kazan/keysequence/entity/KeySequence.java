package com.korur.oba.apps.kazan.keysequence.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * The key sequence of one kind of Kazan item in one organization: the prefix of new keys and the last number handed
 * out.
 *
 * Bigger picture:
 * Keys such as KCTL-23 or KVE-04 are cited in audits, so a number is never handed out twice. Only the repository's
 * native upserts write a row, and the services read its prefix as a scalar, so this entity is never loaded and left
 * stale by a concurrent claim. It does not extend BaseEntity: the organization and the kind are the key, and the row
 * carries no audit columns, since a prefix change is traced in the application log with the user.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "key_sequences", schema = "kazan")
@IdClass(KeySequenceId.class)
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class KeySequence {

    // -------------Atts-----------//

    // Organization the sequence belongs to, set once from the request's checked organization.
    @Id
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
    @Id
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private KeySequenceKind kind;
}
