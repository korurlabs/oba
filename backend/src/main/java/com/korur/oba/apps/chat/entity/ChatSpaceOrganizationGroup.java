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
 * An organization group assigned to a {@link ChatSpace}: every member the group reaches reads the space.
 *
 * Bigger picture:
 * One of the two ways to read a space, beside {@link ChatSpaceMember}. Deleting a group is soft and removes its
 * member rows, so a link to a deleted group stays and every read must ignore it. createdAt is the assignment time.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Column(name = "created_by_id", nullable = true)
    private UUID createdBy;
}
