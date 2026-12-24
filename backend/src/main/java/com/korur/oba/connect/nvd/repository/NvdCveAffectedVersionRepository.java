package com.korur.oba.connect.nvd.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.dto.projection.NvdApplicationCveProjection;
import com.korur.oba.connect.nvd.entity.NvdCveAffectedVersion;

/**
 * Reads and writes the application versions each CVE affects.
 */
@Repository
public interface NvdCveAffectedVersionRepository
        extends JpaRepository<NvdCveAffectedVersion, UUID>, JpaSpecificationExecutor<NvdCveAffectedVersion> {

    List<NvdCveAffectedVersion> findAllByNvdCveIdAndProductId(UUID nvdCveId, UUID productId);

    /**
     * Purpose:
     * Finds every affected version of every application with the id of the CVE that affects it, in one query.
     *
     * Bigger picture:
     * The device check judges every Mac of an organization against the whole feed, so the feed is read once per
     * check and never per Mac. Only the CVE id is joined in, not the CVE row, so the descriptions stay unread.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return one row per affected version, in no particular order
     */
    @Query("""
            SELECT v.productId AS productId, c.cveId AS cveId, v.exactVersion AS exactVersion,
                   v.versionStartIncluding AS versionStartIncluding, v.versionStartExcluding AS versionStartExcluding,
                   v.versionEndIncluding AS versionEndIncluding, v.versionEndExcluding AS versionEndExcluding
            FROM NvdCveAffectedVersion v JOIN NvdCve c ON c.id = v.nvdCveId
            """)
    List<NvdApplicationCveProjection> findAllApplicationCves();

    /**
     * Deletes the affected versions of one application for the given CVEs at once, before NVD's
     * current ones are stored, so a version NVD no longer lists disappears and none is stored twice.
     * The delete runs when called, ahead of the inserts that follow it in the same transaction.
     *
     * @param productId the application
     * @param nvdCveIds the CVE rows
     * @return how many rows were deleted
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM NvdCveAffectedVersion v WHERE v.productId = :productId AND v.nvdCveId IN :nvdCveIds")
    int deleteAllByProductIdAndNvdCveIdIn(@Param("productId") UUID productId,
                                          @Param("nvdCveIds") Collection<UUID> nvdCveIds);
}
