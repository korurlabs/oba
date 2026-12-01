package com.korur.oba.apps.kaya.agentwork.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.dojo.util.FileHashUtil;

/**
 * Puts the loop workflows of an organization where a run is served them from: files of the current,
 * approved version of a required pack named agents. Each publish is a new approved version of that pack
 * that keeps the files of the version before it, so one workflow can change while the others stay.
 */
public final class AgentWorkflowFixture {

    private static final String PACK_NAME = "agents";
    private static final List<String> LOOP_WORKFLOWS = List.of(AgentWorkflowConstant.WORKFLOW_PLAN,
            AgentWorkflowConstant.WORKFLOW_BUILD, AgentWorkflowConstant.WORKFLOW_FIX);

    private AgentWorkflowFixture() {
    }

    /**
     * Publishes every loop workflow with a default text.
     */
    public static void publishAll(JdbcTemplate jdbc, UUID organization, UUID proposer) {
        Map<String, String> contents = new LinkedHashMap<>();
        for (String name : LOOP_WORKFLOWS) {
            contents.put(name, "Follow the " + name + " loop.");
        }
        publish(jdbc, organization, proposer, contents);
    }

    /**
     * Publishes a new version of the agents pack with the workflow at the text and every other file of the
     * version before it.
     *
     * @return the stored workflow file, the row a run records when it is served this text
     */
    public static UUID publish(JdbcTemplate jdbc, UUID organization, UUID proposer, String name, String content) {
        return publish(jdbc, organization, proposer, Map.of(name, content)).get(name);
    }

    /**
     * Publishes a new version of the agents pack with the given workflows and every other file of the
     * version before it.
     *
     * @return the stored workflow file of each given name
     */
    public static Map<String, UUID> publish(JdbcTemplate jdbc, UUID organization, UUID proposer,
            Map<String, String> contents) {
        UUID packId = jdbc.queryForObject("""
                INSERT INTO kaya.packs (organization_id, name, required) VALUES (?, ?, true)
                ON CONFLICT (organization_id, name) DO UPDATE SET required = true
                RETURNING id
                """, UUID.class, organization, PACK_NAME);
        UUID previousVersionId = jdbc.queryForObject(
                "SELECT current_version_id FROM kaya.packs WHERE id = ?", UUID.class, packId);
        Integer number = jdbc.queryForObject(
                "SELECT coalesce(max(number), 0) + 1 FROM kaya.versions WHERE pack_id = ?", Integer.class, packId);
        UUID versionId = jdbc.queryForObject("""
                INSERT INTO kaya.versions (organization_id, pack_id, number, status, proposed_by, source)
                VALUES (?, ?, ?, 'APPROVED'::version_version_status_enum, ?, 'SEED'::version_version_source_enum)
                RETURNING id
                """, UUID.class, organization, packId, number, proposer);
        if (previousVersionId != null) {
            String[] replaced = contents.keySet().stream().map(AgentWorkflowFixture::fileOf).toArray(String[]::new);
            jdbc.update("""
                    INSERT INTO kaya.workflows (organization_id, version_id, content_blob_id, relative_path, title)
                    SELECT organization_id, ?, content_blob_id, relative_path, title FROM kaya.workflows
                    WHERE version_id = ? AND NOT (relative_path = ANY (?))
                    """, versionId, previousVersionId, replaced);
        }
        Map<String, UUID> stored = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : contents.entrySet()) {
            byte[] bytes = entry.getValue().getBytes(StandardCharsets.UTF_8);
            UUID blobId = jdbc.queryForObject("""
                    INSERT INTO kaya.blobs (organization_id, sha256, content, size) VALUES (?, ?, ?, ?)
                    ON CONFLICT (organization_id, sha256) DO UPDATE SET size = EXCLUDED.size
                    RETURNING id
                    """, UUID.class, organization, FileHashUtil.sha256Hex(bytes), bytes, bytes.length);
            stored.put(entry.getKey(), jdbc.queryForObject("""
                    INSERT INTO kaya.workflows (organization_id, version_id, content_blob_id, relative_path, title)
                    VALUES (?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, organization, versionId, blobId, fileOf(entry.getKey()), entry.getKey()));
        }
        jdbc.update("UPDATE kaya.packs SET current_version_id = ? WHERE id = ?", versionId, packId);
        return stored;
    }

    /**
     * Leaves the organization without a current pack version, as one that never approved a workflow.
     */
    public static void unpublishAll(JdbcTemplate jdbc, UUID organization) {
        jdbc.update("UPDATE kaya.packs SET current_version_id = NULL WHERE organization_id = ?", organization);
    }

    private static String fileOf(String name) {
        return name + AgentWorkflowConstant.WORKFLOW_FILE_EXTENSION;
    }
}
