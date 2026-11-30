package com.korur.oba.apps.kazan.pullrequestapproval.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity recording an incident oba raised about "Kazan human approval" check
 * runs: a passing check run that no stored approval explains, or, without a
 * check run ID, a head commit carrying more approval check runs than oba reads.
 *
 * GitHub's check run ID is unique, and a head has at most one row without one,
 * so one cause raises one incident however many rounds or instances see it.
 * The row is written in the transaction that opens the incident ticket, so a
 * report that failed leaves no row and is tried again.
 */
@Entity
@Table(name = "pull_request_approval_check_alerts", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class PullRequestApprovalCheckAlert extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the GitHub integration.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * GitHub's ID of the check run; null for a head whose check runs exceed
     * the read limit.
     */
    @Column(name = "check_run_id", updatable = false, unique = true)
    private Long checkRunId;

    /**
     * Repository as "owner/name", as the approval list spells it.
     */
    @Column(name = "repository_full_name", length = 200, nullable = false, updatable = false)
    private String repositoryFullName;

    /**
     * Number of the pull request whose head carried the check runs.
     */
    @Column(name = "pr_number", nullable = false, updatable = false)
    private Integer number;

    /**
     * Commit the check run is on, 40 hexadecimal characters.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "head_sha", length = 40, nullable = false, updatable = false)
    private String headSha;
}
