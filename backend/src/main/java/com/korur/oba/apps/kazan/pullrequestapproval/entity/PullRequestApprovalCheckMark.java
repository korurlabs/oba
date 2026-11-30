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

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity holding, per organization and repository, how far the approval check
 * alerts have read the closed pull requests: the start of the newest round that
 * read the repository without a GitHub error.
 *
 * The next round reads the pull requests closed since then, with an overlap, so
 * a pull request merged between two rounds, or while oba was down, is still
 * read. A round that failed leaves the mark where it was, so the next round
 * reads the same pull requests again.
 */
@Entity
@Table(name = "pull_request_approval_check_marks", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class PullRequestApprovalCheckMark extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the GitHub integration.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Repository as "owner/name", lower-cased, because GitHub compares
     * repository names ignoring case.
     */
    @Column(name = "repository_full_name", length = 200, nullable = false, updatable = false)
    private String repositoryFullName;

    /**
     * Start of the newest round that read the repository without a GitHub
     * error; every pull request closed before it has been read.
     */
    @Column(name = "checked_until", nullable = false)
    private Instant checkedUntil;
}
