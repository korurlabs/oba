package com.korur.oba.connect.apple.security.entity;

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
 * One CVE an {@link AppleSecurityRelease} fixes, a row of shrine.apple_security_release_cves.
 */
@Entity
@Table(name = "apple_security_release_cves", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleSecurityReleaseCve extends BaseEntity {

    @Column(name = "release_id", nullable = false, updatable = false)
    private UUID releaseId;

    /**
     * The CVE id as Apple lists it, such as CVE-2026-112419.
     */
    @Column(name = "cve_id", length = 32, nullable = false, updatable = false)
    private String cveId;
}
