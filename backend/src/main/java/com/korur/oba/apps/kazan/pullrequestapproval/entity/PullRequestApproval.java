package com.korur.oba.apps.kazan.pullrequestapproval.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Entity representing the approval a person gave to one pull request at one
 * head commit, the record behind the "Kazan human approval" check on GitHub.
 *
 * The approval is bound to headSha: a push makes a new head without the
 * check, which then needs an approval of its own. One approval exists per
 * pull request and head commit. A row is an audit record and is never
 * deleted with its approver, whose account is deleted softly.
 */
@Entity
@Table(name = "pull_request_approvals", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class PullRequestApproval extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the GitHub integration; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Repository as "owner/name", as given in the approval request.
     */
    @Column(name = "repository_full_name", length = 200, nullable = false, updatable = false)
    private String repositoryFullName;

    /**
     * Pull request number within the repository.
     */
    @Column(name = "pr_number", nullable = false, updatable = false)
    private Integer number;

    /**
     * Head commit SHA the person approved, 40 hexadecimal characters.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "head_sha", length = 40, nullable = false, updatable = false)
    private String headSha;

    /**
     * GitHub's ID of the check run posted for the approval; null while GitHub
     * has not confirmed the check: until it answers, or after an answer that
     * left open whether the check exists, until the next approval of the head
     * completes this one.
     */
    @Column(name = "check_run_id", nullable = true)
    private Long checkRunId;

    /**
     * Changed agent configuration paths the approval view warned about.
     *
     * An array rather than a List: other entities store a List of strings as
     * JSON, and Hibernate reuses that JSON type for a List of strings mapped
     * after them, even one marked as an array, which the TEXT[] column
     * refuses at startup.
     */
    @Builder.Default
    @Column(name = "warnings", columnDefinition = "TEXT[]", nullable = false, updatable = false)
    private String[] warnings = new String[0];

    /**
     * Time of the approval.
     */
    @Column(name = "approved_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant approvedAt;

    /**
     * Ticket of the agent run that opened the pull request; null for a pull
     * request no run opened, and set to null when the ticket is deleted.
     */
    @Column(name = "linked_ticket_id", nullable = true, updatable = false)
    private UUID linkedTicketId;

    // -------------Relations-----------//

    /**
     * Person who approved.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "approved_by_user_id", nullable = false, updatable = false)
    private User approvedBy;
}
