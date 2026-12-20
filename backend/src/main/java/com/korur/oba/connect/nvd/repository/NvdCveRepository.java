package com.korur.oba.connect.nvd.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.entity.NvdCve;

/**
 * Reads and writes the CVEs imported from NVD.
 */
@Repository
public interface NvdCveRepository extends JpaRepository<NvdCve, UUID>, JpaSpecificationExecutor<NvdCve> {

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

    List<NvdCve> findAllByCveIdIn(Collection<String> cveIds);
}
