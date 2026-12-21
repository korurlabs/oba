package com.korur.oba.shrine.device.entity;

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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.device.enums.DeviceDeclarationValidity;

/**
 * Purpose:
 * What one Mac last reported about one of its organization's declarations, a row of
 * shrine.device_declaration_statuses.
 *
 * Bigger picture:
 * A Mac reports its declarations as one whole list, so each list replaces every row of the device. The
 * reported server token tells whether the Mac holds the declaration's current version. The id and
 * timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.repository.DeviceDeclarationStatusRepository
 */
@Entity
@Table(name = "device_declaration_statuses", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceDeclarationStatus extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once when the row is made and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device that sent the report. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** Declaration the status is about. */
    @Column(name = "declaration_id", nullable = false, updatable = false)
    private UUID declarationId;

    /** Server token of the copy the Mac holds. */
    @Column(name = "server_token", length = 64, nullable = false, updatable = false)
    private String serverToken;

    /** Whether the declaration is active on the Mac. */
    @Column(name = "active", nullable = false, updatable = false)
    private boolean active;

    /** Whether the Mac found the declaration valid. */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "validity", nullable = false, updatable = false)
    private DeviceDeclarationValidity validity;

    /** The reasons the Mac gave, as it sent them; null when it gave none. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reasons", columnDefinition = "jsonb", nullable = true, updatable = false)
    private List<Object> reasons;

    /** When Ulak stored the report. */
    @Column(name = "reported_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false,
            updatable = false)
    private Instant reportedAt;
}
