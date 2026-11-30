package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.projection.PullRequestApprovalCheckProjection;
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

    /**
     * Reads whether the approval of one pull request at one head commit holds
     * a check run ID, without loading the approval or its approver.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param headSha            head commit SHA
     * @return the approval's ID and check run ID; empty when that head is not approved
     */
    @Query("SELECT a.id AS id, a.checkRunId AS checkRunId FROM PullRequestApproval a "
            + "WHERE a.organizationId = :organizationId AND a.repositoryFullName = :repositoryFullName "
            + "AND a.number = :number AND a.headSha = :headSha")
    Optional<PullRequestApprovalCheckProjection> findCheck(@Param("organizationId") UUID organizationId,
                                                           @Param("repositoryFullName") String repositoryFullName,
                                                           @Param("number") Integer number,
                                                           @Param("headSha") String headSha);

    /**
     * Removes an approval only while it is pending, without a check run ID.
     * Another person may complete a pending approval at the same time with a
     * check GitHub accepted; that approval is kept.
     *
     * @param id ID of the approval
     * @return the number of approvals removed: 0 when the approval holds a check run ID or does not exist
     */
    @Modifying
    @Query("DELETE FROM PullRequestApproval a WHERE a.id = :id AND a.checkRunId IS NULL")
    int deletePendingById(@Param("id") UUID id);
}
