package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;

/**
 * Purpose:
 * Reads the {@link ComplianceFramework}s, such as ISO/IEC 27001.
 *
 * Bigger picture:
 * Frameworks are global seed data, so no lookup takes an organization. The list of
 * the frameworks API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceFrameworkSpecification}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceFrameworkRepository
        extends JpaRepository<ComplianceFramework, UUID>, JpaSpecificationExecutor<ComplianceFramework> {

    /**
     * Purpose:
     * Finds the framework with this key, case ignored.
     *
     * Bigger picture:
     * Compares as the unique index on lower(key) does, so a key that the index treats
     * as taken is also the one found here. Called through
     * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator#ensureFrameworkExists}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param key the framework key, already stripped
     * @return the framework, or empty when no framework has the key
     */
    @Query("SELECT f FROM ComplianceFramework f WHERE lower(f.key) = lower(:key)")
    Optional<ComplianceFramework> findByKeyIgnoreCase(@Param("key") String key);

    /**
     * Purpose:
     * Finds the frameworks with these IDs, ordered by key.
     *
     * Bigger picture:
     * A requirement holds only the ID of its framework, so the requirement list of
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl}
     * reads the frameworks of all its rows in this one query: the keys fill the rows,
     * and the key order is the first default order of the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ids IDs of the frameworks
     * @return the frameworks that exist, ordered by key
     */
    List<ComplianceFramework> findByIdInOrderByKeyAsc(Collection<UUID> ids);
}
