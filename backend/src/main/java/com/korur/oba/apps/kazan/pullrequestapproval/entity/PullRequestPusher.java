package com.korur.oba.apps.kazan.pullrequestapproval.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity recording who opened or pushed to a pull request, one row per
 * GitHub delivery. The login is GitHub's sender of the delivery, which an
 * account cannot forge, so an approval refuses every login recorded here for
 * the pull request.
 *
 * GitHub sends a delivery again under the same delivery ID, which is unique,
 * so a repeated delivery stores nothing twice. A row is never changed.
 */
@Entity
@Table(name = "pull_request_pushers", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class PullRequestPusher extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the GitHub integration the delivery came through;
     * every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Repository as "owner/name", as GitHub named it in the delivery.
     */
    @Column(name = "repository_full_name", length = 200, nullable = false, updatable = false)
    private String repositoryFullName;

    /**
     * Pull request number within the repository.
     */
    @Column(name = "pr_number", nullable = false, updatable = false)
    private Integer number;

    /**
     * Delivery that recorded the pusher.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "action", nullable = false, updatable = false)
    private PullRequestPusherAction action;

    /**
     * GitHub login of the delivery's sender, the account that opened the pull
     * request or pushed to it.
     */
    @Column(name = "sender_login", length = 100, nullable = false, updatable = false)
    private String senderLogin;

    /**
     * Head commit SHA the delivery reported, 40 hexadecimal characters.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "head_sha", length = 40, nullable = false, updatable = false)
    private String headSha;

    /**
     * GitHub's ID of the delivery, unique, so a repeated delivery is stored once.
     */
    @Column(name = "github_delivery_id", length = 64, nullable = false, updatable = false)
    private String githubDeliveryId;

    /**
     * Time Kazan received the delivery.
     */
    @Column(name = "received_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant receivedAt;
}
