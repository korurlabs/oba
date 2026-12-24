package com.korur.oba.connect.apple.security.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;

/**
 * Reads and writes the CVEs each macOS security release fixes.
 */
@Repository
public interface AppleSecurityReleaseCveRepository
        extends JpaRepository<AppleSecurityReleaseCve, UUID>, JpaSpecificationExecutor<AppleSecurityReleaseCve> {

    List<AppleSecurityReleaseCve> findAllByReleaseId(UUID releaseId);

    /**
     * Purpose:
     * Finds the CVEs of several releases in one query.
     *
     * Bigger picture:
     * The device rules read the fixes of every release of the Macs' major versions at once, not one query per
     * release.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param releaseIds the releases
     * @return their CVEs, in no particular order
     */
    List<AppleSecurityReleaseCve> findAllByReleaseIdIn(Collection<UUID> releaseIds);
}
