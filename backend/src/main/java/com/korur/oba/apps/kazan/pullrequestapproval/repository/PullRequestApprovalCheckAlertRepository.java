package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApprovalCheckAlert;

/**
 * Repository interface for PullRequestApprovalCheckAlert entity database operations.
 */
@Repository
public interface PullRequestApprovalCheckAlertRepository extends JpaRepository<PullRequestApprovalCheckAlert, UUID> {

    /**
     * Records that a check run is being alerted on, unless it already was. A
     * concurrent insert of the same check run waits for the other transaction
     * and then records nothing, so two instances never alert on one check.
     *
     * @param checkRunId         GitHub's ID of the check run
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param headSha            commit the check run is on
     * @param organizationId     organization that owns the GitHub integration
     * @return 1 when the check run was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.pull_request_approval_check_alerts
                (id, check_run_id, repository_full_name, pr_number, head_sha, organization_id, created_at, updated_at)
            VALUES (gen_random_uuid(), :checkRunId, :repositoryFullName, :number, :headSha, :organizationId, now(), now())
            ON CONFLICT ON CONSTRAINT pull_request_approval_check_alerts_check_run_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("checkRunId") long checkRunId,
                       @Param("repositoryFullName") String repositoryFullName,
                       @Param("number") int number,
                       @Param("headSha") String headSha,
                       @Param("organizationId") UUID organizationId);

    /**
     * Records that a head commit is being alerted on because it carries more approval check runs
     * than oba reads, unless it already was. A concurrent insert of the same head waits for the
     * other transaction and then records nothing, so two instances never alert on one head.
     *
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param headSha            the head commit
     * @param organizationId     organization that owns the GitHub integration
     * @return 1 when the head was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.pull_request_approval_check_alerts
                (id, check_run_id, repository_full_name, pr_number, head_sha, organization_id, created_at, updated_at)
            VALUES (gen_random_uuid(), NULL, :repositoryFullName, :number, :headSha, :organizationId, now(), now())
            ON CONFLICT (organization_id, repository_full_name, head_sha) WHERE check_run_id IS NULL DO NOTHING
            """, nativeQuery = true)
    int insertHeadIfAbsent(@Param("repositoryFullName") String repositoryFullName,
                           @Param("number") int number,
                           @Param("headSha") String headSha,
                           @Param("organizationId") UUID organizationId);
}
