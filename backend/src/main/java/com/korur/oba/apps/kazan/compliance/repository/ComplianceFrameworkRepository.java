package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;

/**
 * Repository interface for {@link ComplianceFramework} entity reads. Frameworks are
 * global seed data, so no lookup takes an organization. The list of the frameworks
 * API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceFrameworkSpecification}.
 */
@Repository
public interface ComplianceFrameworkRepository
        extends JpaRepository<ComplianceFramework, UUID>, JpaSpecificationExecutor<ComplianceFramework> {

    /**
     * Finds the framework with this key, case ignored, as the unique index on
     * lower(key) compares.
     *
     * @param key the framework key, already stripped
     * @return the framework, or empty when no framework has the key
     */
    @Query("SELECT f FROM ComplianceFramework f WHERE lower(f.key) = lower(:key)")
    Optional<ComplianceFramework> findByKeyIgnoreCase(@Param("key") String key);
}
