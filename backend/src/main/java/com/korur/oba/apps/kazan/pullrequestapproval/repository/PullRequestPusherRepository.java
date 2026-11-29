package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestPusher;

/**
 * Repository interface for PullRequestPusher entity database operations.
 */
@Repository
public interface PullRequestPusherRepository extends JpaRepository<PullRequestPusher, UUID>,
        JpaSpecificationExecutor<PullRequestPusher> {

    /**
     * Lists the GitHub logins that opened or pushed to one pull request, each
     * once, as GitHub wrote them.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the logins, sorted; empty when no delivery was recorded
     */
    @Query(value = """
            SELECT DISTINCT p.sender_login FROM kazan.pull_request_pushers p
            WHERE p.organization_id = :organizationId
              AND p.repository_full_name = :repositoryFullName
              AND p.pr_number = :number
            ORDER BY p.sender_login
            """, nativeQuery = true)
    List<String> findSenderLogins(@Param("organizationId") UUID organizationId,
                                  @Param("repositoryFullName") String repositoryFullName,
                                  @Param("number") int number);
}
