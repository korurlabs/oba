package com.korur.oba.apps.kazan.compliance.entity;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureBaselineEntry;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureRuleEntry;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One check of one managed Mac against the device rules: the outcome and observed value per rule and the baseline
 * the Mac was checked against.
 *
 * Bigger picture:
 * The source of a DEVICE_POSTURE {@link ComplianceEvidence} item, which every DEVICES control of the organization
 * cites. Written once per Mac and check and never changed, so the evidence keeps showing what was judged at that
 * moment. The device is a plain id: it belongs to the shrine device domain, and the snapshot outlives a removed Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Entity
@Table(name = "compliance_device_posture_snapshots", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceDevicePostureSnapshot extends BaseEntity {

    // -------------Atts-----------//

    // Organization whose Mac was checked.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The checked Mac, as the plain id of its shrine device.
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    // The Mac's serial number at the check, the external id of its discovered asset.
    @Column(name = "serial_number", length = 64, nullable = false, updatable = false)
    private String serialNumber;

    // The instant of the check (UTC).
    @Column(name = "checked_at", nullable = false, updatable = false)
    private Instant checkedAt;

    // One entry per device rule, in the order of the rule keys.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "results", columnDefinition = "jsonb", nullable = false, updatable = false)
    private List<ComplianceDevicePostureRuleEntry> results;

    // The six baseline values the Mac was checked against.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "baseline", columnDefinition = "jsonb", nullable = false, updatable = false)
    private ComplianceDevicePostureBaselineEntry baseline;
}
