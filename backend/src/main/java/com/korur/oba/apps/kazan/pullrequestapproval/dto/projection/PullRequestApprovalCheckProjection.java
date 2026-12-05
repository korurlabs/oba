package com.korur.oba.apps.kazan.pullrequestapproval.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The ID and check run ID of one approval, a row of
 * {@link com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository#findCheck}, read
 * without loading the approval or its approver.
 */
public interface PullRequestApprovalCheckProjection {

    /**
     * @return the approval ID
     */
    UUID getId();

    /**
     * @return the ID of the check run GitHub holds for the approval; null while the approval is pending
     */
    Long getCheckRunId();
}
