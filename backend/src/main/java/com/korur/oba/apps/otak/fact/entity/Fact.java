package com.korur.oba.apps.otak.fact.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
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
 * Entity representing a fact, a row of otak.facts: a key of an organization and the counter of
 * its versions. What the fact says lives in its {@link FactVersion} rows, so a change of a
 * fact is a new version of the same key and earlier texts stay readable.
 *
 * Every fact belongs to one organization and is only read and written within it. Its key is
 * unique per organization, which a unique constraint enforces. The organization and the key
 * never change after the insert; only the counter does.
 *
 * Deleting an organization deletes its facts, and deleting a fact deletes its versions, both
 * in the database.
 */
@Entity
@Table(
        name = "facts",
        schema = "otak",
        uniqueConstraints = @UniqueConstraint(
                name = "facts_organization_id_key_uk",
                columnNames = {"organization_id", "key"}))
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Fact extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the fact, set once on create.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Name the fact is looked up by, set once on create: upper-case letters and digits in
     * groups joined by single hyphens, which a check constraint enforces.
     */
    @Column(name = "key", length = 100, nullable = false, updatable = false)
    private String key;

    /**
     * Number of the newest version; 0 only until the first version is written.
     */
    @Column(name = "latest_version_number", nullable = false)
    private int latestVersionNumber;
}
