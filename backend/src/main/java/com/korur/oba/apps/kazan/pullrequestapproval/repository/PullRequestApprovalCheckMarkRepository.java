package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApprovalCheckMark;

/**
 * Repository interface for PullRequestApprovalCheckMark entity database operations.
 */
@Repository
public interface PullRequestApprovalCheckMarkRepository extends JpaRepository<PullRequestApprovalCheckMark, UUID> {

    /**
     * Finds the mark of one repository.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", lower-cased
     * @return the mark; empty before the first round that read the repository without an error
     */
    Optional<PullRequestApprovalCheckMark> findByOrganizationIdAndRepositoryFullName(UUID organizationId,
                                                                                    String repositoryFullName);

    /**
     * Moves the mark of one repository forward to the start of a round that read it without an
     * error, creating the mark on the first such round. A mark that is already later stays, so an
     * instance whose round started earlier but finished last never moves it back.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", lower-cased
     * @param checkedUntil       start of the round
     * @return 1 when the mark was created or moved, 0 when it already was at or after the round start
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.pull_request_approval_check_marks AS m
                (id, repository_full_name, checked_until, organization_id, created_at, updated_at)
            VALUES (gen_random_uuid(), :repositoryFullName, :checkedUntil, :organizationId, now(), now())
            ON CONFLICT ON CONSTRAINT pull_request_approval_check_marks_organization_repository_uk
            DO UPDATE SET checked_until = EXCLUDED.checked_until,
                          updated_at = now()
            WHERE m.checked_until < EXCLUDED.checked_until
            """, nativeQuery = true)
    int advance(@Param("organizationId") UUID organizationId,
                @Param("repositoryFullName") String repositoryFullName,
                @Param("checkedUntil") Instant checkedUntil);
}
