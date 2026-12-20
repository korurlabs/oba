package com.korur.oba.connect.nvd.entity;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;

// 4. Internal
import com.korur.oba.connect.nvd.enums.NvdCvssSeverity;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * One CVE as NVD lists it, a row of shrine.nvd_cves. A re-import overwrites every field with NVD's
 * current values; the versions it affects are {@link NvdCveAffectedVersion} rows.
 */
@Entity
@Table(name = "nvd_cves", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class NvdCve extends BaseEntity {

    /**
     * The CVE id, such as CVE-2026-17720.
     */
    @Column(name = "cve_id", length = 32, nullable = false, updatable = false)
    private String cveId;

    @Column(name = "published_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant publishedAt;

    @Column(name = "last_modified_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant lastModifiedAt;

    /**
     * NVD's analysis status, such as Analyzed, Modified or Rejected.
     */
    @Column(name = "vuln_status", length = 32, nullable = false)
    private String vulnStatus;

    /**
     * The CVSS version of the score, 3.1, 4.0 or 3.0; null, with the score and severity, when NVD
     * gives none of them.
     */
    @Column(name = "cvss_version", length = 8, nullable = true)
    private String cvssVersion;

    @Column(name = "cvss_base_score", precision = 3, scale = 1, nullable = true)
    private BigDecimal cvssBaseScore;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "cvss_severity", nullable = true)
    private NvdCvssSeverity cvssSeverity;

    /**
     * NVD's English description, cut to 2000 characters; null when NVD gives none.
     */
    @Column(name = "description", length = 2000, nullable = true)
    private String description;
}
