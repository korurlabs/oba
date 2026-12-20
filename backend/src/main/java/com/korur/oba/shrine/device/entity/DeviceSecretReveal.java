package com.korur.oba.shrine.device.entity;

// 1. Framework-level
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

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

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.device.enums.DeviceSecretKind;

/**
 * Purpose:
 * One reveal of a Mac's secret by an OWNER, a row of shrine.device_secret_reveals.
 *
 * Bigger picture:
 * The rows of the last hour are the organization's reveal budget. The row never holds the secret; the
 * reason is in the audit log. The id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Entity
@Table(name = "device_secret_reveals", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceSecretReveal extends BaseEntity {

    /** Organization that manages the Mac, never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device whose secret was revealed. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** Which secret was revealed. */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private DeviceSecretKind kind;

    /** The OWNER who revealed it. */
    @Column(name = "revealed_by_user_id", nullable = false, updatable = false)
    private UUID revealedByUserId;

    /** When it was revealed; the budget counts by this time. */
    @Column(name = "revealed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false,
            updatable = false)
    private Instant revealedAt;
}
