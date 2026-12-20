package com.korur.oba.connect.nvd.entity;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Versions of one {@link NvdCpeProduct} an {@link NvdCve} affects, a row of
 * shrine.nvd_cve_affected_versions: one exact version, or a range with at most one start and one
 * end bound as NVD gives them. A row without any bound means every version.
 */
@Entity
@Table(name = "nvd_cve_affected_versions", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class NvdCveAffectedVersion extends BaseEntity {

    @Column(name = "nvd_cve_id", nullable = false, updatable = false)
    private UUID nvdCveId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(name = "exact_version", length = 64, nullable = true, updatable = false)
    private String exactVersion;

    @Column(name = "version_start_including", length = 64, nullable = true, updatable = false)
    private String versionStartIncluding;

    @Column(name = "version_start_excluding", length = 64, nullable = true, updatable = false)
    private String versionStartExcluding;

    @Column(name = "version_end_including", length = 64, nullable = true, updatable = false)
    private String versionEndIncluding;

    @Column(name = "version_end_excluding", length = 64, nullable = true, updatable = false)
    private String versionEndExcluding;
}
