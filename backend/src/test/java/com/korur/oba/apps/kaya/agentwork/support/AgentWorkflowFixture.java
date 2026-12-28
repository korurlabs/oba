package com.korur.oba.apps.kaya.agentwork.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Puts the loop workflows of an organization where the start of a run looks for them: the newest release
 * of the organization's repository {@link ObaIntegrationTest#APPROVAL_REPOSITORY}, the repository the plans
 * of the agent run tests name, lists their paths. Each publish stores a new release of that repository
 * whose manifest lists exactly the given workflows.
 */
public final class AgentWorkflowFixture {

    private static final String PACK_NAME = "agents";
    private static final String KEY_ID = "test-key";
    private static final String SIGNATURE = "s".repeat(88);
    private static final List<String> LOOP_WORKFLOWS = List.of(AgentWorkflowConstant.WORKFLOW_PLAN,
            AgentWorkflowConstant.WORKFLOW_BUILD, AgentWorkflowConstant.WORKFLOW_FIX);

    private AgentWorkflowFixture() {
    }

    /**
     * Releases every loop workflow.
     */
    public static void publishAll(JdbcTemplate jdbc, UUID organization, UUID proposer) {
        publish(jdbc, organization, proposer, LOOP_WORKFLOWS);
    }

    /**
     * Stores a new release of the organization's repository that delivers the named workflows and no
     * other, listing the repository as ACTIVE first when it is not listed yet.
     *
     * @param names the workflow names, such as agent-run-plan
     * @return the repository the release belongs to
     */
    public static UUID publish(JdbcTemplate jdbc, UUID organization, UUID proposer, Collection<String> names) {
        String repositoryName = ObaIntegrationTest.APPROVAL_REPOSITORY;
        UUID repositoryId = jdbc.queryForObject("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url) VALUES (?, ?, ?)
                ON CONFLICT (organization_id, remote_url)
                DO UPDATE SET status = 'ACTIVE'::repository_repository_status_enum
                RETURNING id
                """, UUID.class, organization, repositoryName.substring(repositoryName.indexOf('/') + 1),
                "github.com/" + repositoryName);
        publishIn(jdbc, organization, proposer, repositoryId, names);
        return repositoryId;
    }

    /**
     * Stores a new release of the given repository of the organization that delivers the named workflows and no
     * other.
     *
     * @param names the workflow names, such as agent-run-plan
     */
    public static void publishIn(JdbcTemplate jdbc, UUID organization, UUID proposer, UUID repositoryId,
            Collection<String> names) {
        // A release names the approved pack version that caused it. This pack is required nowhere and has no
        // current version, so no composition of the tests picks it up.
        UUID packId = jdbc.queryForObject("""
                INSERT INTO kaya.packs (organization_id, name) VALUES (?, ?)
                ON CONFLICT (organization_id, name) WHERE deleted_at IS NULL DO UPDATE SET name = EXCLUDED.name
                RETURNING id
                """, UUID.class, organization, PACK_NAME);
        UUID versionId = jdbc.queryForObject("""
                INSERT INTO kaya.versions (organization_id, pack_id, number, status, proposed_by, source)
                VALUES (?, ?, (SELECT coalesce(max(number), 0) + 1 FROM kaya.versions WHERE pack_id = ?),
                        'APPROVED'::version_version_status_enum, ?, 'SEED'::version_version_source_enum)
                RETURNING id
                """, UUID.class, organization, packId, packId, proposer);
        List<String> entries = new ArrayList<>();
        for (String name : names) {
            byte[] content = ("Follow the " + name + " loop.").getBytes(StandardCharsets.UTF_8);
            entries.add(String.format("{\"path\":\"%s\",\"sha256\":\"%s\",\"mode\":\"FILE\",\"size\":%d,"
                    + "\"alwaysOn\":false,\"ownerId\":\"%s\",\"versionId\":\"%s\"}",
                    pathOf(name), FileHashUtil.sha256Hex(content), content.length, packId, versionId));
        }
        String manifest = "[" + String.join(",", entries) + "]";
        jdbc.update("""
                INSERT INTO kaya.releases (repository_id, number, cause_version_id, manifest, manifest_sha256,
                                           signature, key_id)
                VALUES (?, (SELECT coalesce(max(number), 0) + 1 FROM kaya.releases WHERE repository_id = ?), ?,
                        ?::jsonb, ?, ?, ?)
                """, repositoryId, repositoryId, versionId, manifest,
                FileHashUtil.sha256Hex(manifest.getBytes(StandardCharsets.UTF_8)), SIGNATURE, KEY_ID);
    }

    /**
     * Leaves every repository of the organization without a release, as an organization that never
     * approved a workflow.
     */
    public static void unpublishAll(JdbcTemplate jdbc, UUID organization) {
        jdbc.update("DELETE FROM kaya.releases WHERE repository_id IN "
                + "(SELECT id FROM kaya.repositories WHERE organization_id = ?)", organization);
    }

    /**
     * The path in the repository at which a release delivers the workflow.
     */
    public static String pathOf(String name) {
        return ".agents/workflows/" + name + AgentWorkflowConstant.WORKFLOW_FILE_EXTENSION;
    }
}
