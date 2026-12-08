package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Proves the access matrix of the backup endpoints through the real security chain: a GUEST is
 * refused everywhere, a MEMBER reads both lists but is refused every write, and an ADMIN and an
 * OWNER read and write.
 */
class BackupSourceAccessIT extends AbstractBackupSourceIT {

    private static final String INSUFFICIENT_ROLE_CODE = "ORG_SEC_003";

    private Tenant tenant;
    private RequestPostProcessor guest;
    private RequestPostProcessor member;
    private RequestPostProcessor admin;
    private RequestPostProcessor owner;
    private UUID connectionId;
    private UUID subscriptionId;
    private UUID sourceId;

    @BeforeEach
    void setUpTenantWithOneSource() {
        tenant = newTenant();
        OrganizationMember guestMember = createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.GUEST);
        guest = jwtOf(guestMember.getUser());
        member = jwtOf(tenant.member().getUser());
        admin = jwtOf(tenant.admin().getUser());
        owner = jwtOf(tenant.owner().getUser());
        connectionId = insertConnection(tenant.organization().getId());
        subscriptionId = UUID.randomUUID();
        insertSubscription(connectionId, subscriptionId);
        sourceId = insertSource(tenant.organization().getId(), connectionId, "Prod");
        when(azureResourceManagerClient.getPostgresFlexibleServer(any(), any()))
                .thenReturn(Optional.of(new AzurePostgresServerPayload(7, false, null)));
        when(azureResourceManagerClient.listPostgresFlexibleBackups(any(), any())).thenReturn(Optional.of(List.of()));
    }

    private MockHttpServletRequestBuilder[] readsAs(RequestPostProcessor jwt) {
        return new MockHttpServletRequestBuilder[] {
                in(tenant, get(SOURCES_PATH), jwt, null),
                in(tenant, get(SOURCES_PATH + "/" + sourceId), jwt, null),
                in(tenant, get(RUNS_PATH), jwt, null)
        };
    }

    private MockHttpServletRequestBuilder[] writesAs(RequestPostProcessor jwt) {
        String newServer = resourceId(subscriptionId, "new-" + uniqueSuffix().substring(0, 6));
        insertPostgresServerAsset(tenant.organization().getId(), newServer);
        String body = sourceBody(connectionId, newServer, null);
        return new MockHttpServletRequestBuilder[] {
                in(tenant, post(SOURCES_PATH), jwt, body),
                in(tenant, post("/kazan/backup-vaults"), jwt, "{\"connectionId\":\"" + connectionId
                        + "\",\"resourceId\":\"" + vaultResourceId(subscriptionId, "prod-backups") + "\"}"),
                in(tenant, post(SOURCES_PATH + "/" + sourceId + "/sync"), jwt, null),
                in(tenant, delete(SOURCES_PATH + "/" + sourceId), jwt, null)
        };
    }

    private void assertRefused(MockHttpServletRequestBuilder[] requests) throws Exception {
        for (MockHttpServletRequestBuilder request : requests) {
            MvcResult result = mockMvc.perform(request).andExpect(status().isForbidden()).andReturn();
            assertThat(result.getResponse().getContentAsString()).contains(INSUFFICIENT_ROLE_CODE);
        }
    }

    @Test
    void guest_isRefusedEveryEndpoint() throws Exception {
        assertRefused(readsAs(guest));
        assertRefused(writesAs(guest));
    }

    @Test
    void member_readsListsAndDetail() throws Exception {
        for (MockHttpServletRequestBuilder request : readsAs(member)) {
            mockMvc.perform(request).andExpect(status().isOk());
        }
    }

    @Test
    void member_isRefusedEveryWrite_andChangesNothing() throws Exception {
        assertRefused(writesAs(member));

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?",
                tenant.organization().getId())).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND status = 'PENDING'",
                sourceId)).isEqualTo(1L);
    }

    @Test
    void admin_createsSyncsAndDeletes() throws Exception {
        MockHttpServletRequestBuilder[] writes = writesAs(admin);
        mockMvc.perform(writes[0]).andExpect(status().isCreated());
        mockMvc.perform(writes[2]).andExpect(status().isOk());
        mockMvc.perform(writes[3]).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND deleted", sourceId)).isEqualTo(1L);
    }

    @Test
    void owner_createsSyncsAndDeletes() throws Exception {
        MockHttpServletRequestBuilder[] writes = writesAs(owner);
        mockMvc.perform(writes[0]).andExpect(status().isCreated());
        mockMvc.perform(writes[2]).andExpect(status().isOk());
        mockMvc.perform(writes[3]).andExpect(status().isOk());
    }

    @Test
    void userOutsideTheOrganization_isRefused() throws Exception {
        RequestPostProcessor outsider = jwtOf(createUser());
        mockMvc.perform(in(tenant, get(SOURCES_PATH), outsider, null)).andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, post(SOURCES_PATH + "/" + sourceId + "/sync"), outsider, null))
                .andExpect(status().isForbidden());
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND last_synced_at IS NULL",
                sourceId)).isEqualTo(1L);
        // The organization check runs before any Azure read.
        verify(azureResourceManagerClient, never()).getPostgresFlexibleServer(any(), any());
    }
}
