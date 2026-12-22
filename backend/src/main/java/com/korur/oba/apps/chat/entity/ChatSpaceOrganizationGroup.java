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
 * Entity representing an organization group assigned to a {@link ChatSpace}:
 * every member the group reaches reads the space.
 *
 * The group is a plain ID column, because it belongs to the access domain and
 * is soft-deleted. A link to a deleted group is ignored by every read rather
 * than removed, since the group's member rows go with it. createdAt is when
 * the group was assigned. One row per space and group.
 */
@Entity
@Table(name = "chat_space_organization_groups", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ChatSpaceOrganizationGroup extends BaseEntity {

    // -------------Atts-----------//

    @Column(name = "space_id", nullable = false)
    private UUID spaceId;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    /**
     * User who assigned the group; null once that user is deleted.
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdBy;
}
