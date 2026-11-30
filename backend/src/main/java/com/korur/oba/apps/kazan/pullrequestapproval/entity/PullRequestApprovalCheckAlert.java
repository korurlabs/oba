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
 * Entity recording a passing "Kazan human approval" check run that no stored
 * approval explains, once oba has raised an incident for it.
 *
 * GitHub's check run ID is unique, so one check raises one incident however
 * many rounds or instances see it. The row is written in the transaction that
 * opens the incident ticket, so a report that failed leaves no row and is
 * tried again.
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
     * GitHub's ID of the check run.
     */
    @Column(name = "check_run_id", nullable = false, updatable = false, unique = true)
    private Long checkRunId;

    /**
     * Repository as "owner/name", as the approval list spells it.
     */
    @Column(name = "repository_full_name", length = 200, nullable = false, updatable = false)
    private String repositoryFullName;

    /**
     * Number of the open pull request whose head carried the check.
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
