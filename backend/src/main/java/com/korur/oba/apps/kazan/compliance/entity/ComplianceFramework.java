package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.Immutable;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Represents a framework an organization measures itself against, such as
 * ISO/IEC 27001:2022.
 *
 * Bigger picture:
 * Frameworks are global seed data with no organization: migrations write them and
 * the application only reads them, which {@link Immutable} enforces. Each holds its
 * {@link ComplianceRequirement} rows, and one control can serve requirements of
 * several frameworks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Entity
@Immutable
@Table(name = "compliance_frameworks", schema = "kazan")
@SuperBuilder
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceFramework extends BaseEntity {

    // -------------Atts-----------//

    // Key as the framework publishes it (ISO27001:2022), unique with case ignored.
    @Column(name = "key", length = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH, nullable = false)
    private String key;

    // Display name of the framework in lists and pickers.
    @Column(name = "name", length = 255, nullable = false)
    private String name;

    // Published edition, since one framework can exist in several editions.
    @Column(name = "version", length = 32, nullable = false)
    private String version;

    // Body that publishes the framework, shown next to its name.
    @Column(name = "publisher", length = 255, nullable = false)
    private String publisher;

    // Our own one-line description, never text of the framework.
    @Column(name = "description", length = 2000, nullable = true)
    private String description;
}
