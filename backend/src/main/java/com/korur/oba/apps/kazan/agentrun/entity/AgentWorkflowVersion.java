package com.korur.oba.apps.kazan.agentrun.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity holding one published version of a named agent workflow, the text
 * Kazan serves a run instead of a workflow file of the checkout, so a branch
 * cannot change what its own run follows.
 *
 * A version is never changed after its publish, apart from which version of
 * a workflow is active: a run records the version it was served, so a later
 * publish never rewrites what an earlier run followed. One row exists per
 * version of a workflow, and at most one version of a workflow of an
 * organization is active.
 *
 * Organization and publisher are plain ids, not relations, so reading a
 * version loads no entity of another domain.
 */
@Entity
@Table(name = "agent_workflow_versions", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentWorkflowVersion extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization the workflow belongs to; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Workflow name; the table accepts only agent-run-plan, agent-run-build
     * and agent-run-fix.
     */
    @Column(name = "name", length = AgentRunConstant.MAX_WORKFLOW_NAME_LENGTH, nullable = false, updatable = false)
    private String name;

    /**
     * Version number within the workflow, starting at 1.
     */
    @Column(name = "version_number", nullable = false, updatable = false)
    private Integer versionNumber;

    /**
     * Text of the workflow, 1 to 100,000 characters.
     */
    @Column(name = "content", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String content;

    /**
     * SHA-256 of the content, 64 hexadecimal characters, which a run's brief
     * names beside the version.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "content_sha256", length = AgentRunConstant.SHA256_LENGTH, nullable = false, updatable = false)
    private String contentSha256;

    /**
     * Commit of the source repository the content was published from, 40
     * hexadecimal characters.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "source_commit", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = false, updatable = false)
    private String sourceCommit;

    /**
     * Person who published the version.
     */
    @Column(name = "published_by_user_id", nullable = false, updatable = false)
    private UUID publishedByUserId;

    /**
     * Time of the publish.
     */
    @Column(name = "published_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant publishedAt;

    /**
     * Whether runs are served this version; a publish makes the new version
     * the active one.
     */
    @Builder.Default
    @Column(name = "active", nullable = false)
    private boolean active = false;
}
