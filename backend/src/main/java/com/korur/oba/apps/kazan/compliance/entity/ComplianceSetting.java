package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;

/**
 * Purpose:
 * Holds the compliance settings of one organization: the key prefixes of new
 * controls, risks, assets, evidence and playbooks and the counters their numbers come from.
 *
 * Bigger picture:
 * Named for the whole compliance area, so later settings of the area join the same
 * row. The organization ID is the key, so the entity does not extend
 * {@link com.korur.oba.dojo.entity.BaseEntity}, whose ID is generated; it carries
 * the same audit annotations instead. No row reads as the default prefixes of
 * {@link ComplianceSettingConstant} and counters 0.
 *
 * The counters are read-only in this entity: only the atomic upserts of
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository}, such as
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository#incrementAndGetControlKeyCounter},
 * raise them, so a prefix save never writes back a stale counter.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-29
 * @updated 2026-12-06
 */
@Entity
@Table(name = "compliance_settings", schema = "kazan")
@EntityListeners(AuditingEntityListener.class)
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceSetting {

    // -------------Atts-----------//

    // Organization the settings belong to, set once from the request's checked organization.
    @Id
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Prefix of the keys of new controls; existing keys keep theirs, and the database checks the shape.
    @Builder.Default
    @Column(name = "control_key_prefix", length = 10, nullable = false)
    private String controlKeyPrefix = ComplianceSettingConstant.DEFAULT_CONTROL_KEY_PREFIX;

    // Last control number handed out; read-only here, only the repository's atomic upsert raises it.
    @Builder.Default
    @Setter(AccessLevel.NONE)
    @Column(name = "control_key_counter", nullable = false, insertable = false, updatable = false)
    private int controlKeyCounter = ComplianceSettingConstant.DEFAULT_KEY_COUNTER;

    // Prefix of the keys of new risks; existing keys keep theirs, and the database checks the shape.
    @Builder.Default
    @Column(name = "risk_key_prefix", length = 10, nullable = false)
    private String riskKeyPrefix = ComplianceSettingConstant.DEFAULT_RISK_KEY_PREFIX;

    // Last risk number handed out; read-only here, only the repository's atomic upsert raises it.
    @Builder.Default
    @Setter(AccessLevel.NONE)
    @Column(name = "risk_key_counter", nullable = false, insertable = false, updatable = false)
    private int riskKeyCounter = ComplianceSettingConstant.DEFAULT_KEY_COUNTER;

    // Prefix of the keys of new assets; existing keys keep theirs, and the database checks the shape.
    @Builder.Default
    @Column(name = "asset_key_prefix", length = 10, nullable = false)
    private String assetKeyPrefix = ComplianceSettingConstant.DEFAULT_ASSET_KEY_PREFIX;

    // Last asset number handed out; read-only here, only the repository's atomic upsert raises it.
    @Builder.Default
    @Setter(AccessLevel.NONE)
    @Column(name = "asset_key_counter", nullable = false, insertable = false, updatable = false)
    private int assetKeyCounter = ComplianceSettingConstant.DEFAULT_KEY_COUNTER;

    // Prefix of the keys of new evidence; existing keys keep theirs, and the database checks the shape.
    @Builder.Default
    @Column(name = "evidence_key_prefix", length = 10, nullable = false)
    private String evidenceKeyPrefix = ComplianceSettingConstant.DEFAULT_EVIDENCE_KEY_PREFIX;

    // Last evidence number handed out; read-only here, only the repository's atomic upsert raises it.
    @Builder.Default
    @Setter(AccessLevel.NONE)
    @Column(name = "evidence_key_counter", nullable = false, insertable = false, updatable = false)
    private int evidenceKeyCounter = ComplianceSettingConstant.DEFAULT_KEY_COUNTER;

    // Prefix of the keys of new playbooks; existing keys keep theirs, and the database checks the shape.
    @Builder.Default
    @Column(name = "playbook_key_prefix", length = 10, nullable = false)
    private String playbookKeyPrefix = ComplianceSettingConstant.DEFAULT_PLAYBOOK_KEY_PREFIX;

    // Last playbook number handed out; read-only here, only the repository's atomic upsert raises it.
    @Builder.Default
    @Setter(AccessLevel.NONE)
    @Column(name = "playbook_key_counter", nullable = false, insertable = false, updatable = false)
    private int playbookKeyCounter = ComplianceSettingConstant.DEFAULT_KEY_COUNTER;

    // Prefix of the keys of new drills; existing keys keep theirs, and the database checks the shape.
    @Builder.Default
    @Column(name = "drill_key_prefix", length = 10, nullable = false)
    private String drillKeyPrefix = ComplianceSettingConstant.DEFAULT_DRILL_KEY_PREFIX;

    // Last drill number handed out; read-only here, only the repository's atomic upsert raises it.
    @Builder.Default
    @Setter(AccessLevel.NONE)
    @Column(name = "drill_key_counter", nullable = false, insertable = false, updatable = false)
    private int drillKeyCounter = ComplianceSettingConstant.DEFAULT_KEY_COUNTER;

    // Moment the row was created, set by the auditing listener.
    @CreatedDate
    @Setter(AccessLevel.PRIVATE)
    @Column(name = "created_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant createdAt;

    // Moment of the last change, set by the auditing listener.
    @LastModifiedDate
    @Setter(AccessLevel.PRIVATE)
    @Column(name = "updated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant updatedAt;

    // The member who created the row; null when the row came from the counter upsert or the user is deleted.
    @Column(name = "created_by", nullable = true, updatable = false)
    private UUID createdBy;

    // The member who last saved the settings; null when none did or the user is deleted.
    @Column(name = "updated_by", nullable = true)
    private UUID updatedBy;
}
