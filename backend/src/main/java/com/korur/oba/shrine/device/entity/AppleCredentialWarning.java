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

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Records that the OWNERs and ADMINs of an organization were emailed that a credential of its Apple
 * connection nears its end or has ended, a row of shrine.apple_credential_warnings.
 *
 * Bigger picture:
 * The daily check reports an ending credential every day. A warning is emailed only when its row is new,
 * so each credential, end date and threshold is warned about once, also across restarts and instances.
 * A renewed credential has a new end date and is warned about again when that one nears.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.repository.AppleCredentialWarningRepository
 */
@Entity
@Table(name = "apple_credential_warnings", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleCredentialWarning extends BaseEntity {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "connection_id", nullable = false, updatable = false)
    private UUID connectionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "credential", length = 32, nullable = false, updatable = false)
    private AppleExpiringCredential credential;

    /**
     * The end date the warning was about.
     */
    @Column(name = "not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant notAfter;

    /**
     * Days before the end the warning stands for; 0 once the credential has ended.
     */
    @Column(name = "threshold_days", nullable = false, updatable = false)
    private int thresholdDays;
}
