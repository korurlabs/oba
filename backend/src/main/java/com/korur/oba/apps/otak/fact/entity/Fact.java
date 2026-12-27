package com.korur.oba.apps.otak.fact.entity;

// 1. Framework-level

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
 * Purpose:
 * Holds one key of an organization and the counter of its versions, a row of otak.facts. The text lives in
 * {@link FactVersion} rows, so a change is a new version of the same key and earlier texts stay readable.
 *
 * Bigger picture:
 * A key is unique per organization. Only the counter changes. Deletes cascade in SQL: organization to fact to version.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Entity
@Table(name = "facts", schema = "otak")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Fact extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the fact, set once on create.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Lookup name, set once. A check constraint enforces groups of upper-case letters and digits joined by one hyphen.
    @Column(name = "key", length = 100, nullable = false, updatable = false)
    private String key;

    // Number of the newest version; 0 only until the first version is written.
    @Column(name = "latest_version_number", nullable = false)
    private int latestVersionNumber;
}
