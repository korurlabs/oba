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
 * Purpose:
 * Holds one version of a {@link Fact}, a row of otak.fact_versions: what it says, its source, who looks after it, until
 * when it holds and who may hear it. Other content is a new version, so what was approved is exactly what was proposed.
 *
 * Bigger picture:
 * Only the status and the people and moments of its decisions change. A check ties the moments to the status; unique
 * indexes allow one proposed and one approved version per fact. It was proposed when created. A composite foreign key
 * keeps it in the organization of its fact. The database clears the id of a deleted user, so it outlives its people.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Entity
@Table(name = "fact_versions", schema = "otak")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class FactVersion extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the version, set once on create from its fact.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Place of the version in the history of its fact, starting at 1.
    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    // What the fact says, plain text of 1 to 4000 characters.
    @Column(name = "text", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String text;

    // Where the text comes from, so that a reader can check it; never empty.
    @Column(name = "source", length = 500, nullable = false, updatable = false)
    private String source;

    // Last day the version holds, a calendar day in UTC. It has ended from the next day on.
    @Column(name = "end_date", nullable = false, updatable = false)
    private LocalDate endDate;

    // User who looks after the content, or null once that user is deleted.
    @Column(name = "owner_user_id", nullable = true, updatable = false)
    private UUID ownerUserId;

    // User who proposed the version, or null once that user is deleted.
    @Column(name = "proposed_by_user_id", nullable = true, updatable = false)
    private UUID proposedByUserId;

    // User who approved the version, or null when it was never approved or that user is deleted.
    @Column(name = "approved_by_user_id", nullable = true)
    private UUID approvedByUserId;

    // Moment the version was approved; empty while PROPOSED, and kept once RETIRED.
    @Column(name = "approved_at", nullable = true)
    private Instant approvedAt;

    // User who retired the version, or null when it is not retired or that user is deleted.
    @Column(name = "retired_by_user_id", nullable = true)
    private UUID retiredByUserId;

    // Moment the version was retired; set only while RETIRED.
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

    // Set once. A relation, as versions are filtered and sorted on its key; no cascade, as a version does not own it.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fact_id", nullable = false, updatable = false)
    private Fact fact;
}
