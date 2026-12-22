package com.korur.oba.shrine.device.entity;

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
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One declaration of Apple's declarative device management that every managed Mac of an organization
 * receives, a row of shrine.device_declarations.
 *
 * Bigger picture:
 * A Mac keeps the server token of each declaration it holds and fetches a declaration again only when the
 * listed token differs, so the token changes exactly when the payload does.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.repository.DeviceDeclarationRepository
 */
@Entity
@Table(name = "device_declarations", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceDeclaration extends BaseEntity {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "identifier", length = 255, nullable = false, updatable = false)
    private String identifier;

    @Column(name = "type", length = 255, nullable = false)
    private String type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> payload;

    @Column(name = "server_token", length = 64, nullable = false)
    private String serverToken;

    /**
     * The day an update enforcement's deadline counts from: the day its target version was first saved. Kept
     * out of the payload, which the Mac receives as it is; null for every other declaration.
     */
    @Column(name = "deadline_start_day", nullable = true)
    private LocalDate deadlineStartDay;
}
