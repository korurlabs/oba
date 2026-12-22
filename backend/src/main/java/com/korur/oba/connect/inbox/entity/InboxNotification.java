package com.korur.oba.connect.inbox.entity;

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
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.access.enums.App;

/**
 * A notice to one user, inside one organization, that something in an app needs attention, such as
 * a ticket assigned to them or a mention.
 *
 * The row is removed with its organization or its recipient; when the user who caused it is
 * removed, the notification stays and the actor becomes null. A notification is not an audit
 * record, so it has no soft delete.
 */
@Entity
@Table(name = "inbox_notifications", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class InboxNotification extends BaseEntity {

    // -------------Atts-----------//

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /**
     * User whose inbox shows the notification.
     */
    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    /**
     * User whose action caused the notification; null when the system caused it or the user has been
     * removed.
     */
    @Column(name = "actor_id", nullable = true)
    private UUID actorId;

    /**
     * App the notification belongs to. Every {@link App} constant must also be a value of the
     * PostgreSQL type shrine_inbox_notification_app_enum, so a new app needs an ALTER TYPE
     * shrine_inbox_notification_app_enum ADD VALUE migration before it can receive a notification.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "app", nullable = false)
    private App app;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false)
    private InboxNotificationKind kind;

    /**
     * Copy of the source title taken when the notification is written, so a later rename of the
     * source does not change what the recipient was told.
     */
    @Column(name = "subject", length = 300, nullable = false)
    private String subject;

    /**
     * In-app location the notification opens. It starts with a single slash and holds no backslash,
     * control character or whitespace, because a browser turns such a path into another host.
     */
    @Column(name = "path", length = 500, nullable = false)
    private String path;

    /**
     * Time the recipient read the notification; null while it is unread.
     */
    @Column(name = "read_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant readAt;
}
