package com.korur.oba.apps.chat.entity;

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
 * Entity representing a user named on the member list of a {@link ChatSpace}.
 *
 * The space is a plain ID column rather than a relation: a to-one relation to
 * the soft-deleted space would have to load eagerly, and member lookups only
 * need the ID. createdAt is the join time. One row per space and user.
 */
@Entity
@Table(name = "chat_space_members", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ChatSpaceMember extends BaseEntity {

    // -------------Atts-----------//

    @Column(name = "space_id", nullable = false)
    private UUID spaceId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;
}
