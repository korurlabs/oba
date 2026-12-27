package com.korur.oba.apps.otak.fact.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing one version of a {@link Fact}, a row of otak.fact_versions: what the fact
 * says, where that comes from, who looks after it, until when it holds and who may hear it.
 *
 * The content never changes after the insert, so what was approved is exactly what was
 * proposed; other content is a new version. Only the status and the people and moments of its
 * decisions change. A check constraint ties the moments to the status, and unique indexes allow
 * at most one proposed and one approved version per fact. The created moment is the moment of
 * the proposal.
 *
 * A composite foreign key keeps the version in the organization of its fact. The people are
 * plain ids, and the database clears each one when its user is deleted, so a version outlives
 * the people it names.
 */
@Entity
@Table(
        name = "fact_versions",
        schema = "otak",
        uniqueConstraints = @UniqueConstraint(
                name = "fact_versions_fact_id_version_number_uk",
                columnNames = {"fact_id", "version_number"}))
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class FactVersion extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the version, set once on create from its fact.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Place of the version in the history of its fact, starting at 1.
     */
    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    /**
     * What the fact says, plain text of 1 to 4000 characters.
     */
    @Column(name = "text", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String text;

    /**
     * Where the text comes from, so that a reader can check it; never empty.
     */
    @Column(name = "source", length = 500, nullable = false, updatable = false)
    private String source;

    /**
     * Last day the version holds, a calendar day in UTC. It has ended from the next day on.
     */
    @Column(name = "end_date", nullable = false, updatable = false)
    private LocalDate endDate;

    /**
     * User who looks after the content, or null once that user is deleted.
     */
    @Column(name = "owner_user_id", nullable = true, updatable = false)
    private UUID ownerUserId;

    /**
     * User who proposed the version, or null once that user is deleted.
     */
    @Column(name = "proposed_by_user_id", nullable = true, updatable = false)
    private UUID proposedByUserId;

    /**
     * User who approved the version, or null when it was never approved or that user is deleted.
     */
    @Column(name = "approved_by_user_id", nullable = true)
    private UUID approvedByUserId;

    /**
     * Moment the version was approved; empty while PROPOSED, and kept once RETIRED.
     */
    @Column(name = "approved_at", nullable = true)
    private Instant approvedAt;

    /**
     * User who retired the version, or null when it is not retired or that user is deleted.
     */
    @Column(name = "retired_by_user_id", nullable = true)
    private UUID retiredByUserId;

    /**
     * Moment the version was retired; set only while RETIRED.
     */
    @Column(name = "retired_at", nullable = true)
    private Instant retiredAt;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "visibility", nullable = false, updatable = false)
    private FactVisibility visibility;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private FactStatus status;

    // -------------Relations-----------//

    /**
     * Fact the version belongs to, set once on create. A relation and not a plain id, because
     * versions are filtered and sorted on the key, which only the fact holds.
     *
     * No cascade: the version does not own the fact. Deleting a fact removes its versions
     * through the foreign key's ON DELETE CASCADE.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fact_id", nullable = false, updatable = false)
    private Fact fact;
}
