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
import java.time.Instant;
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * One macOS security release Apple published, a row of shrine.apple_security_releases.
 *
 * Releases are public facts shared by every organization, so the row has no organization. The CVEs
 * the release fixes are {@link AppleSecurityReleaseCve} rows, read from the release's security notes.
 */
@Entity
@Table(name = "apple_security_releases", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleSecurityRelease extends BaseEntity {

    /**
     * The version a Mac reports once updated, such as 26.7.4; a bare major release is stored as 27.0.
     */
    @Column(name = "product_version", length = 16, nullable = false, updatable = false)
    private String productVersion;

    @Column(name = "major_version", nullable = false, updatable = false)
    private int majorVersion;

    /**
     * Build of the release while Apple's update feed lists it; null for an older release.
     */
    @Column(name = "build_version", length = 16, nullable = true)
    private String buildVersion;

    @Column(name = "release_date", nullable = false)
    private LocalDate releaseDate;

    /**
     * Apple's security notes page of the release; null when Apple published no CVE entries for it.
     */
    @Column(name = "advisory_url", length = 255, nullable = true)
    private String advisoryUrl;

    /**
     * When the CVEs of the security notes page were stored; null while they are still to be read.
     */
    @Column(name = "cves_imported_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant cvesImportedAt;
}
