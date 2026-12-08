package com.korur.oba.apps.kazan.compliance.entity;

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
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementTheme;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Represents one requirement of a framework, such as the Annex A control A.8.13 of
 * ISO/IEC 27001:2022.
 *
 * Bigger picture:
 * Requirements are global seed data with no organization: migrations write them
 * and the application only reads them, which {@link Immutable} enforces. Only the
 * code and the short title come from the framework; description and guidance are
 * our own wording, never text of the framework. Whether a
 * requirement applies to an organization is a {@link ComplianceApplicability}, and
 * the controls that serve it hold it in {@link ComplianceControl#getRequirements()}.
 * The framework is held as its plain ID, not as a relation, so loading a
 * requirement never loads its framework; a response that shows the framework key
 * reads the frameworks of a whole list in one query through
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository}.
 * The database foreign key still guards that the framework exists.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Entity
@Immutable
@Table(name = "compliance_requirements", schema = "kazan")
@SuperBuilder
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceRequirement extends BaseEntity {

    // -------------Atts-----------//

    // Framework key, a slash and the code (ISO27001:2022/A.8.13), unique with case ignored.
    @Column(name = "key", length = 64, nullable = false)
    private String key;

    // Code as the framework publishes it (A.8.13), unique within the framework with case ignored.
    @Column(name = "code", length = 32, nullable = false)
    private String code;

    // ID of the framework the requirement belongs to; a plain column, so reads never load the framework itself.
    @Column(name = "framework_id", nullable = false)
    private UUID frameworkId;

    // Short title only, never text of the framework.
    @Column(name = "title", length = 255, nullable = false)
    private String title;

    // What the requirement asks, in our own words, never text of the framework.
    @Column(name = "description", columnDefinition = "TEXT", nullable = false)
    private String description;

    // How organizations typically meet the requirement, in our own words and neutral to any organization.
    @Column(name = "guidance", columnDefinition = "TEXT", nullable = false)
    private String guidance;

    // -------------Enums-----------//

    // Null for a framework whose requirements have no themes.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "theme", nullable = true)
    private ComplianceRequirementTheme theme;
}
