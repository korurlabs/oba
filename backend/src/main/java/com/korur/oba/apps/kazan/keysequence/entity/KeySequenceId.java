package com.korur.oba.apps.kazan.keysequence.entity;

// 1. Framework-level

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.io.Serializable;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * The identity of a {@link KeySequence}: the organization and the kind of item it numbers.
 *
 * Bigger picture:
 * An organization has at most one sequence per kind, so the pair is the whole key and no surrogate ID is needed. JPA
 * requires the id class to be serializable and to compare by value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Getter
@Setter
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class KeySequenceId implements Serializable {

    // The organization the sequence numbers keys for.
    private UUID organizationId;

    // The kind of item the sequence numbers.
    private KeySequenceKind kind;
}
