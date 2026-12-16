package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Shared setup of the risk register ITs: request bodies, creates through the API as the tenant's admin, and
 * rows of other domains (pull request shares, backup runs) inserted straight into the database.
 *
 * Bigger picture:
 * The asset, risk and evidence ITs drive the register end to end through the API, while the create paths of
 * other domains are not under test, so their rows are inserted directly.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
abstract class AbstractComplianceRegisterIT extends AbstractTenantIT {

    // Endpoint of the asset register.
    protected static final String ASSETS = "/kazan/compliance/assets";

    // Endpoint of the risk register.
    protected static final String RISKS = "/kazan/compliance/risks";

    // Endpoint of the evidence register.
    protected static final String EVIDENCE = "/kazan/compliance/evidence";

    // Endpoint of the organization's controls.
    protected static final String CONTROLS = "/kazan/compliance/controls";

    /**
     * Purpose:
     * Builds the key prefix endpoint of an organization.
     *
     * Bigger picture:
     * Key prefixes belong to the organization, not to one app, so they are read and saved through the shrine
     * key sequence endpoint, whose path carries the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @return the endpoint path
     */
    protected static String keySequences(Tenant tenant) {
        return "/organizations/" + tenant.id() + "/key-sequences";
    }

    /**
     * Purpose:
     * Builds the body of a prefix update that sets one kind.
     *
     * Bigger picture:
     * The tests change one prefix at a time, and kinds left out keep theirs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param kind the key kind, such as CONTROL
     * @param prefix the new prefix
     * @return the JSON body
     */
    protected static String prefixBody(String kind, String prefix) {
        return "{\"prefixes\":[{\"kind\":\"" + kind + "\",\"prefix\":\"" + prefix + "\"}]}";
    }

    /**
     * Purpose:
     * Holds the IDs of an inserted backup source and its one run.
     *
     * Bigger picture:
     * Backup run evidence names the run, while the source delete tests need the source it belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param sourceId ID of the backup source
     * @param runId ID of its run
     */
    protected record BackupRunIds(UUID sourceId, UUID runId) {
    }

    /**
     * Purpose:
     * Builds an asset request with fixed category, location and C/I/A levels, owned by the tenant's OWNER.
     *
     * Bigger picture:
     * Tests vary only the name, status and retirement reason, the fields whose rules they check; a null status
     * or reason is sent as JSON null. An asset owner must be an active member of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param tenant the organization, whose OWNER member owns the asset
     * @param name the asset name
     * @param status the status, or null
     * @param retirementReason the retirement reason, or null
     * @return the JSON body
     */
    protected static String assetBody(Tenant tenant, String name, String status, String retirementReason) {
        // 1. Quote the status, or send JSON null when none is given.
        String statusJson = "null";
        if (status != null) {
            statusJson = "\"" + status + "\"";
        }

        // 2. Quote the retirement reason, or send JSON null when none is given.
        String reasonJson = "null";
        if (retirementReason != null) {
            reasonJson = "\"" + retirementReason + "\"";
        }

        // 3. Fill the fixed fields around the varied ones.
        return """
                {"name":"%s","category":"INFRASTRUCTURE","ownerId":"%s","location":"Azure",
                 "confidentiality":"HIGH","integrity":"HIGH","availability":"LOW","status":%s,
                 "retirementReason":%s}""".formatted(name, tenant.owner().getUser().getId(), statusJson, reasonJson);
    }

    /**
     * Purpose:
     * Builds an open draft risk request with likelihood 4 and impact 3 on the given assets.
     *
     * Bigger picture:
     * A risk needs at least one asset, so every risk body names its assets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization, whose OWNER member owns the risk
     * @param title the risk title
     * @param assetIds IDs of the assets the risk is on
     * @return the JSON body
     */
    protected static String riskBody(Tenant tenant, String title, String... assetIds) {
        return """
                {"title":"%s","ownerId":"%s","likelihood":4,"impact":3,"treatment":"REDUCTION",
                 "status":"OPEN","approval":"DRAFT","assetIds":%s}""".formatted(title, riskOwnerId(tenant),
                idArray(assetIds));
    }

    /**
     * Purpose:
     * Names the member who owns the risks the bodies create: the tenant's OWNER.
     *
     * Bigger picture:
     * A risk owner must be an active member of the organization, and approvals must include them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param tenant the organization and its members
     * @return the user ID of the owner
     */
    protected static String riskOwnerId(Tenant tenant) {
        return tenant.owner().getUser().getId().toString();
    }

    /**
     * Purpose:
     * Builds an evidence request of the given type, collected on 2026-12-01, with an optional source field.
     *
     * Bigger picture:
     * The source field depends on the type (pull request share, ticket or backup run), so tests name it; a null
     * field leaves the source out, as FILE evidence does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param type the evidence type
     * @param sourceField the JSON name of the source field, or null
     * @param sourceId the source ID
     * @return the JSON body
     */
    protected static String evidenceBody(String type, String sourceField, Object sourceId) {
        String source = "";
        if (sourceField != null) {
            source = ",\"" + sourceField + "\":\"" + sourceId + "\"";
        }
        return """
                {"title":"Audit logs","type":"%s","collectedAt":"2026-12-01"%s}""".formatted(type, source);
    }

    /**
     * Purpose:
     * Renders IDs as a JSON array of strings.
     *
     * Bigger picture:
     * Create and update bodies take ID lists, written by hand to keep the bodies readable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ids the IDs
     * @return the JSON array
     */
    protected static String idArray(String... ids) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < ids.length; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"').append(ids[i]).append('"');
        }
        return json.append(']').toString();
    }

    /**
     * Purpose:
     * Builds a risk update request: the fields of {@link #riskBody} with the given assets, the given requirement and
     * vulnerability lists, and the version the edit is based on.
     *
     * Bigger picture:
     * A risk update carries the full new set of every link list, so a list left out of the body is refused, and
     * every client write names the version it read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization, whose OWNER member owns the risk
     * @param title the risk title
     * @param assetIds the JSON array of asset IDs, at least one
     * @param controlIds the JSON array of control IDs
     * @param vulnerabilityIds the JSON array of vulnerability IDs
     * @param version the risk version the edit is based on
     * @return the JSON body
     */
    protected static String riskUpdateBody(Tenant tenant, String title, String assetIds, String controlIds,
                                           String vulnerabilityIds, long version) {
        return """
                {"title":"%s","ownerId":"%s","likelihood":4,"impact":3,"treatment":"REDUCTION",
                 "status":"OPEN","approval":"DRAFT","assetIds":%s,"controlIds":%s,"vulnerabilityIds":%s,
                 "version":%d}""".formatted(title, riskOwnerId(tenant), assetIds, controlIds, vulnerabilityIds,
                version);
    }

    /**
     * Purpose:
     * Builds an evidence update request: the fields of {@link #evidenceBody}, the full control list and the version
     * the edit is based on.
     *
     * Bigger picture:
     * The controls an evidence item proves are replaced together with its fields, so every update names them all.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param type the evidence type
     * @param sourceField the JSON name of the source field, or null
     * @param sourceId the source ID
     * @param controlIds the JSON array of control IDs
     * @param version the evidence version the edit is based on
     * @return the JSON body
     */
    protected static String evidenceUpdateBody(String type, String sourceField, Object sourceId, String controlIds,
                                               long version) {
        String body = evidenceBody(type, sourceField, sourceId);
        int end = body.lastIndexOf('}');
        return body.substring(0, end) + ",\"controlIds\":" + controlIds + ",\"version\":" + version + "}";
    }

    /**
     * Purpose:
     * Adds a version field to a JSON object body, such as an asset body or a link replace.
     *
     * Bigger picture:
     * Updates must name the version the client read, or they are refused before the controller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param body a JSON object without a version field
     * @param version the version to send
     * @return the JSON body with the version as its last field
     */
    protected static String withVersion(String body, long version) {
        int end = body.lastIndexOf('}');
        return body.substring(0, end) + ",\"version\":" + version + "}";
    }

    /**
     * Purpose:
     * Builds a control update request named after the control, expected text "expected", weight 5, no requirement
     * links, the full asset list and the version the edit is based on.
     *
     * Bigger picture:
     * The requirements and assets of a control are replaced together with its fields, so every control edit names
     * both lists in full.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the control name
     * @param assetIds the JSON array of asset IDs
     * @param version the control version the edit is based on
     * @return the JSON body
     */
    protected static String controlUpdateBody(String name, String assetIds, long version) {
        return ("{\"name\":\"%s\",\"expected\":\"expected\",\"weight\":5,\"requirementIds\":[],"
                + "\"assetIds\":%s,\"version\":%d}").formatted(name, assetIds, version);
    }

    /**
     * Purpose:
     * Sends a PUT with a body as the tenant's admin.
     *
     * Bigger picture:
     * Register updates need the admin role, and each update carries the full link lists of its item.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param path the endpoint
     * @param body the JSON body
     * @return the result to assert on
     * @throws Exception if the request cannot be performed
     */
    protected ResultActions putAsAdmin(Tenant tenant, String path, String body) throws Exception {
        return mockMvc.perform(in(tenant, put(path), jwtOf(tenant.admin().getUser()), body));
    }

    /**
     * Purpose:
     * Posts a body as the tenant's admin.
     *
     * Bigger picture:
     * Register writes need the admin role, so creates in the setup go through the admin.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param path the endpoint
     * @param body the JSON body
     * @return the result to assert on
     * @throws Exception if the request cannot be performed
     */
    protected ResultActions postAsAdmin(Tenant tenant, String path, String body) throws Exception {
        return mockMvc.perform(in(tenant, post(path), jwtOf(tenant.admin().getUser()), body));
    }

    /**
     * Purpose:
     * Expects 201 and reads the ID of the created item.
     *
     * Bigger picture:
     * Tests build on items they created, so the setup needs their IDs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param actions the create result
     * @return the ID of the created item
     * @throws Exception if the request cannot be performed
     */
    protected String createdId(ResultActions actions) throws Exception {
        MvcResult result = actions.andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    /**
     * Purpose:
     * Expects 200 and reads the version of the changed item from the response.
     *
     * Bigger picture:
     * Every write bumps the version, so a test that writes the same row again must send the version the first
     * write answered, as a client that reloads would.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param actions the result of an update or link replace that answers the item
     * @return the version after the write
     * @throws Exception if the response cannot be read
     */
    protected long versionIn(ResultActions actions) throws Exception {
        MvcResult result = actions.andExpect(status().isOk()).andReturn();
        return Long.parseLong(read(result, "$.data.version"));
    }

    /**
     * Purpose:
     * Reads the stored version of a control from the database.
     *
     * Bigger picture:
     * The control asset replace answers the linked assets, not the control, so tests read the control version
     * from its row to send it on the next write or to check the bump.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param controlId the control ID
     * @return the stored version
     */
    protected long controlVersion(String controlId) {
        return count("SELECT version FROM kazan.compliance_controls WHERE id = ?::uuid", controlId);
    }

    /**
     * Purpose:
     * Creates an active asset through the API.
     *
     * Bigger picture:
     * Assets come first in the register: risks are on assets and controls protect them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param name the asset name
     * @return the asset ID
     * @throws Exception if the request cannot be performed
     */
    protected String createAsset(Tenant tenant, String name) throws Exception {
        return createdId(postAsAdmin(tenant, ASSETS, assetBody(tenant, name, null, null)));
    }

    /**
     * Purpose:
     * Creates an open draft risk on the given assets through the API.
     *
     * Bigger picture:
     * Link and list tests need risks whose key and number come from the real counter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param title the risk title
     * @param assetIds IDs of the assets the risk is on
     * @return the risk ID
     * @throws Exception if the request cannot be performed
     */
    protected String createRisk(Tenant tenant, String title, String... assetIds) throws Exception {
        return createdId(postAsAdmin(tenant, RISKS, riskBody(tenant, title, assetIds)));
    }

    /**
     * Purpose:
     * Creates a control with weight 5 through the API.
     *
     * Bigger picture:
     * Controls protect assets and evidence proves them, so link tests need one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param name the control name
     * @return the control ID
     * @throws Exception if the request cannot be performed
     */
    protected String createControl(Tenant tenant, String name) throws Exception {
        return createdId(postAsAdmin(tenant, CONTROLS,
                "{\"name\":\"%s\",\"expected\":\"expected\",\"weight\":5}".formatted(name)));
    }

    /**
     * Purpose:
     * Creates a FILE evidence item through the API.
     *
     * Bigger picture:
     * FILE evidence needs no source of another domain, so it is the simplest item to build on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @return the evidence ID
     * @throws Exception if the request cannot be performed
     */
    protected String createFileEvidence(Tenant tenant) throws Exception {
        return createdId(postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null)));
    }

    /**
     * Purpose:
     * Inserts an open pull request share of the organization, authored by its member.
     *
     * Bigger picture:
     * A shared pull request can prove a control, and the share create path is not under test here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @return the share ID
     */
    protected UUID insertShare(Tenant tenant) {
        UUID shareId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.pull_request_shares (id, organization_id, author_id, github_repository_id,
                    repository_full_name, number, title, github_author_login, head_ref, base_ref, status)
                VALUES (?, ?, ?, 1, 'acme/app', 7, 'A change', 'octo', 'feature', 'main',
                    'OPEN'::kazan_pull_request_share_status_enum)
                """, shareId, tenant.organization().getId(), tenant.member().getUser().getId());
        return shareId;
    }

    /**
     * Purpose:
     * Inserts an Azure connection with a listed subscription, a backup source on it and one run of that source,
     * all of the organization.
     *
     * Bigger picture:
     * A completed backup run can prove a backup control, and the sync that stores runs is not under test here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @return the IDs of the source and its run
     */
    protected BackupRunIds insertRun(Tenant tenant) {
        // 1. Insert a connected Azure connection of the organization.
        UUID organizationId = tenant.organization().getId();
        UUID connectionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, ?, ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, connectionId, "Connection " + connectionId, UUID.randomUUID(), UUID.randomUUID(),
                "subject-" + connectionId, organizationId);

        // 2. List a subscription on the connection, which the backup source lives in.
        UUID subscriptionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.azure_connection_subscriptions (subscription_id, display_name, state, connection_id)
                VALUES (?, 'Production', 'Enabled', ?)
                """, subscriptionId, connectionId);

        // 3. Insert a backup source of a PostgreSQL server in that subscription.
        UUID sourceId = UUID.randomUUID();
        String server = "srv-" + sourceId.toString().substring(0, 8);
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?)
                """, sourceId, organizationId, connectionId, "/subscriptions/" + subscriptionId
                + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/" + server,
                subscriptionId, server, "Source " + server);

        // 4. Insert one completed run of the source.
        UUID runId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, status, started_by,
                    started_at, finished_at, synced_at)
                VALUES (?, ?, ?, 'run-1', 'COMPLETED'::kazan_backup_run_status_enum,
                    'SCHEDULED'::kazan_backup_run_started_by_enum, now(), now(), now())
                """, runId, organizationId, sourceId);
        return new BackupRunIds(sourceId, runId);
    }

    /**
     * Purpose:
     * Creates a board with one ticket through the Kazan API as the member, so the member is the only person on
     * the board.
     *
     * Bigger picture:
     * A ticket can prove a control only for a reader who may see its board, so the tests choose who else joins
     * it. The API creates the board's backlog and sprint, which a ticket needs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param tenant the organization and its members
     * @return the ticket ID
     * @throws Exception if a request cannot be performed
     */
    protected UUID createTicketOnTheMembersBoard(Tenant tenant) throws Exception {
        // 1. Create a board with a prefix no other test uses; its creator becomes its only member.
        RequestPostProcessor memberJwt = jwtOf(tenant.member().getUser());
        String prefix = "E" + uniqueSuffix().substring(0, 8).toUpperCase();
        String boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), memberJwt,
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // 2. Create a sprint on the board to hold the ticket.
        String sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), memberJwt,
                        "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // 3. Create the ticket in that sprint.
        String ticketId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), memberJwt,
                        "{\"title\":\"Rotate keys\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\","
                                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        return UUID.fromString(ticketId);
    }

    /**
     * Purpose:
     * Puts the user on the board of the ticket as a viewer.
     *
     * Bigger picture:
     * A viewer is the lowest board role, and any board role lets a user see the board's tickets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param ticketId ID of the ticket whose board the user joins
     * @param userId ID of the user
     */
    protected void joinBoardOfTicket(UUID ticketId, UUID userId) {
        jdbcTemplate.update("""
                INSERT INTO kazan.board_members (id, role, board_id, user_id)
                SELECT gen_random_uuid(), 'VIEWER'::kazan_board_member_role_enum, board_id, ?
                FROM kazan.tickets WHERE id = ?
                """, userId, ticketId);
    }
}
