package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Shared setup of the risk register ITs: request bodies, creates through the API as
 * the tenant's admin, and rows of other domains (pull request shares, backup runs)
 * inserted straight into the database, since their create paths are not under test.
 */
abstract class AbstractComplianceRegisterIT extends AbstractTenantIT {

    protected static final String ASSETS = "/kazan/compliance/assets";
    protected static final String RISKS = "/kazan/compliance/risks";
    protected static final String EVIDENCE = "/kazan/compliance/evidence";
    protected static final String CONTROLS = "/kazan/compliance/controls";
    protected static final String SETTINGS = "/kazan/compliance/settings";

    /** IDs of an inserted backup source and its one run. */
    protected record BackupRunIds(UUID sourceId, UUID runId) {
    }

    protected static String assetBody(String name, String status, String retirementReason) {
        String statusJson = "null";
        if (status != null) {
            statusJson = "\"" + status + "\"";
        }
        String reasonJson = "null";
        if (retirementReason != null) {
            reasonJson = "\"" + retirementReason + "\"";
        }
        return """
                {"name":"%s","category":"INFRASTRUCTURE","ownerRole":"Lead Engineer","location":"Azure",
                 "confidentiality":"HIGH","integrity":"HIGH","availability":"LOW","status":%s,
                 "retirementReason":%s}""".formatted(name, statusJson, reasonJson);
    }

    protected static String riskBody(String title, String... assetIds) {
        return """
                {"title":"%s","ownerRole":"CISO","likelihood":4,"impact":3,"treatment":"REDUCTION",
                 "status":"OPEN","approval":"DRAFT","assetIds":%s}""".formatted(title, idArray(assetIds));
    }

    protected static String evidenceBody(String type, String sourceField, Object sourceId) {
        String source = "";
        if (sourceField != null) {
            source = ",\"" + sourceField + "\":\"" + sourceId + "\"";
        }
        return """
                {"title":"Audit logs","type":"%s","collectedAt":"2026-12-01"%s}""".formatted(type, source);
    }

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

    protected ResultActions postAsAdmin(Tenant tenant, String path, String body) throws Exception {
        return mockMvc.perform(in(tenant, post(path), jwtOf(tenant.admin().getUser()), body));
    }

    protected String createdId(ResultActions actions) throws Exception {
        MvcResult result = actions.andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    protected String createAsset(Tenant tenant, String name) throws Exception {
        return createdId(postAsAdmin(tenant, ASSETS, assetBody(name, null, null)));
    }

    protected String createRisk(Tenant tenant, String title, String... assetIds) throws Exception {
        return createdId(postAsAdmin(tenant, RISKS, riskBody(title, assetIds)));
    }

    protected String createControl(Tenant tenant, String name) throws Exception {
        return createdId(postAsAdmin(tenant, CONTROLS,
                "{\"name\":\"%s\",\"expected\":\"expected\",\"weight\":5}".formatted(name)));
    }

    protected String createFileEvidence(Tenant tenant) throws Exception {
        return createdId(postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null)));
    }

    /** Inserts an open pull request share of the organization, authored by its member, and returns its ID. */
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
     * Inserts an Azure connection with a listed subscription, a backup source on it and
     * one run of that source, all of the organization.
     */
    protected BackupRunIds insertRun(Tenant tenant) {
        UUID organizationId = tenant.organization().getId();
        UUID connectionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, ?, ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, connectionId, "Connection " + connectionId, UUID.randomUUID(), UUID.randomUUID(),
                "subject-" + connectionId, organizationId);
        UUID subscriptionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.azure_connection_subscriptions (subscription_id, display_name, state, connection_id)
                VALUES (?, 'Production', 'Enabled', ?)
                """, subscriptionId, connectionId);
        UUID sourceId = UUID.randomUUID();
        String server = "srv-" + sourceId.toString().substring(0, 8);
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, server_name, name)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?)
                """, sourceId, organizationId, connectionId, "/subscriptions/" + subscriptionId
                + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/" + server,
                subscriptionId, server, "Source " + server);
        UUID runId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, kind, completed_at,
                    synced_at)
                VALUES (?, ?, ?, 'run-1', 'FULL'::kazan_backup_run_kind_enum, now(), now())
                """, runId, organizationId, sourceId);
        return new BackupRunIds(sourceId, runId);
    }
}
