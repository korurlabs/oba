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
 * Purpose:
 * A user named on the member list of a {@link ChatSpace}, who therefore reads the space.
 *
 * Bigger picture:
 * One of the two ways to read a space, beside {@link ChatSpaceOrganizationGroup}. The space is an ID column because a
 * relation to the soft-deleted space would load eagerly. createdAt is the join time; one row per space and user.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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
