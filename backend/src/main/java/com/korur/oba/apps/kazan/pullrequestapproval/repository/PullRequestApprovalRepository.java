package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;

/**
 * Repository interface for PullRequestApproval entity database operations.
 */
@Repository
public interface PullRequestApprovalRepository extends JpaRepository<PullRequestApproval, UUID>,
        JpaSpecificationExecutor<PullRequestApproval> {

    /**
     * Finds the approval of one pull request at one head commit.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param headSha            head commit SHA
     * @return the approval; empty when that head is not approved
     */
    Optional<PullRequestApproval> findByOrganizationIdAndRepositoryFullNameAndNumberAndHeadSha(
            UUID organizationId, String repositoryFullName, Integer number, String headSha);
}
