package com.korur.oba.shrine.device.entity;

// 1. Framework-level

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;

/**
 * Purpose:
 * The latest answer of a Mac to one kind of inventory command, a row of shrine.device_inventory.
 *
 * Bigger picture:
 * The data holds only the allowlisted fields of the answer, never the raw answer, because a
 * SecurityInfo answer also carries the escrowed recovery key and the Mac's tokens. A newer answer
 * replaces the data and the read time, so the row is the device's current state of that kind. The id
 * and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.repository.DeviceInventoryRepository
 */
@Entity
@Table(name = "device_inventory", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceInventory extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once when the row is made and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device that gave the answer. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** The command the answer belongs to; one row per device and kind. */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private DeviceInventoryKind kind;

    /** The allowlisted fields of the answer, by Apple's field name; a nested field by its dotted path. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> data;

    /** When Ulak read the answer. */
    @Column(name = "collected_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant collectedAt;
}
