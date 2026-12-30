package com.korur.oba.apps.skills.guardrail.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailCategory;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;

/**
 * A guardrail of one {@link com.korur.oba.apps.skills.version.entity.Version}: a standing limit for the
 * organization's agents, delivered as .agents/rules/guardrails/name.md in a pack or a repository's root
 * project.
 *
 * The whole file is the blob named by contentBlobId and is delivered byte-exact, so its body loads as an
 * always-on rule that gives the reason; the other fields are an index extracted from its frontmatter, from
 * which a release renders each provider's permissions and hooks.
 *
 * A {@link GuardrailType#PERMISSION} has a {@link PermissionGuardType}, a {@link GuardrailDecision} and 1 to
 * 20 provider-neutral patterns, and no event, matcher or script. A {@link GuardrailType#HOOK} has a
 * {@link GuardrailHookEvent}, an optional matcher and a script below .agents/hooks/, and no guard type,
 * decision or patterns. The database checks both shapes. The name is the file name without .md and is unique within its version.
 *
 * The organization, the version and the blob are plain ids, so this domain sits below the version domain
 * and loads no entity of another domain.
 *
 * Read through {@link com.korur.oba.apps.skills.guardrail.repository.GuardrailRepository} by
 * {@link com.korur.oba.apps.skills.guardrail.service.GuardrailQueryService}; written only through
 * {@link com.korur.oba.apps.skills.guardrail.service.GuardrailService}, which the render domain calls on parse;
 * composed by the release domain.
 */
@Entity
@Table(name = "guardrails", schema = "skills")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Guardrail extends BaseEntity {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "version_id", nullable = false, updatable = false)
    private UUID versionId;

    @Column(name = "content_blob_id", nullable = false, updatable = false)
    private UUID contentBlobId;

    // The file name below .agents/rules/guardrails/ without .md.
    @Column(name = "name", length = 60, nullable = false)
    private String name;

    // Mapped to the PostgreSQL enum guardrail_guardrail_category_enum.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "category", nullable = false)
    private GuardrailCategory category;

    @Column(name = "description", length = 4000)
    private String description;

    // Mapped to the PostgreSQL enum guardrail_guardrail_type_enum.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false)
    private GuardrailType type;

    // Mapped to the PostgreSQL enum guardrail_permission_guard_type_enum; null for a HOOK.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "guard_type")
    private PermissionGuardType guardType;

    // Mapped to the PostgreSQL enum guardrail_guardrail_decision_enum; null for a HOOK.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "decision")
    private GuardrailDecision decision;

    // The provider-neutral patterns of a PERMISSION, in file order; empty for a HOOK.
    @Builder.Default
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "patterns", columnDefinition = "jsonb", nullable = false)
    private List<String> patterns = new ArrayList<>();

    // Mapped to the PostgreSQL enum guardrail_guardrail_hook_event_enum; null for a PERMISSION.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "event")
    private GuardrailHookEvent event;

    // The tool names a HOOK runs for, joined by |; null or * for every tool, and always null for a PERMISSION.
    @Column(name = "matcher", length = 200)
    private String matcher;

    // The script of a HOOK, relative to .agents/hooks/; null for a PERMISSION.
    @Column(name = "script", length = 500)
    private String script;
}
