package com.korur.oba.apps.otak.outreach.repository;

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
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;

/**
 * Repository interface for {@link OutreachTestSend} entity database operations. A test send
 * has no organization of its own, so it is only read by its outreach after the caller has
 * checked that outreach in the organization.
 */
@Repository
public interface OutreachTestSendRepository
        extends JpaRepository<OutreachTestSend, UUID>, JpaSpecificationExecutor<OutreachTestSend> {

    /**
     * Reads every test send of one outreach, newest first, with the id as tie-breaker so the
     * order is stable. Served by the index on (outreach_id, sent_at DESC).
     *
     * @param outreachId the outreach, already checked in the caller's organization
     * @return the test sends, empty when the outreach has none
     */
    @Query("""
            SELECT t FROM OutreachTestSend t
            WHERE t.outreachId = :outreachId
            ORDER BY t.sentAt DESC, t.id ASC
            """)
    List<OutreachTestSend> findNewestFirst(@Param("outreachId") UUID outreachId);
}
