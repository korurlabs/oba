package com.korur.oba.connect.apple.security.repository;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;

/**
 * Reads and writes the macOS security releases Apple published.
 */
@Repository
public interface AppleSecurityReleaseRepository
        extends JpaRepository<AppleSecurityRelease, UUID>, JpaSpecificationExecutor<AppleSecurityRelease> {

    /**
     * Holds a transaction-scoped advisory lock until commit, so the imports of two pods that run at
     * once write one after the other and the second sees what the first stored.
     *
     * @param lockKey the import's lock key
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS import_lock",
            nativeQuery = true)
    long lockImport(@Param("lockKey") String lockKey);

    List<AppleSecurityRelease> findAllByProductVersionIn(Collection<String> productVersions);

    /**
     * Finds the releases whose security notes are to be read: every release whose notes were never
     * read, and a recent release whose notes were last read before the given time, because Apple keeps
     * adding entries to the notes of a release for months. Releases never read come first, then the
     * ones read longest ago, so a bounded run reaches all of them over a few runs. Served by the partial
     * index on releases with notes.
     *
     * @param releasedSince the first release date whose notes are read again
     * @param readBefore    the time before which notes read are read again
     * @param limit         the most releases to return
     * @return the releases
     */
    @Query("""
            SELECT r FROM AppleSecurityRelease r
            WHERE r.advisoryUrl IS NOT NULL
              AND (r.cvesImportedAt IS NULL
                   OR (r.cvesImportedAt < :readBefore AND r.releaseDate >= :releasedSince))
            ORDER BY r.cvesImportedAt ASC NULLS FIRST, r.releaseDate DESC, r.productVersion DESC
            """)
    List<AppleSecurityRelease> findAllWithNotesToRead(@Param("releasedSince") LocalDate releasedSince,
                                                      @Param("readBefore") Instant readBefore,
                                                      Limit limit);

    /**
     * Finds every stored release of the given major versions. The table holds a few hundred rows, so no index on
     * the major version is needed.
     *
     * @param majorVersions the major versions, such as 15 and 26
     * @return the releases of those major versions, in no particular order
     */
    List<AppleSecurityRelease> findAllByMajorVersionIn(Collection<Integer> majorVersions);
}
